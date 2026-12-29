/*
 * Copyright 2025-2026 Johannes Zemlin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package ai.koryki.iql.rules;

import ai.koryki.catalog.Tables;
import ai.koryki.iql.BlockColumns;
import ai.koryki.iql.BlockRegistryCollector;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SelectScopeCollector;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.Visitor;
import ai.koryki.iql.Walker;
import ai.koryki.iql.query.*;
import ai.koryki.iql.query.Set;
import ai.koryki.iql.validate.FunctionValidator;
import java.math.BigInteger;
import java.util.*;
import org.antlr.v4.runtime.RuleContext;

/**
 * Replaces the alias in {@code count(x)} and {@code count_distinct(x)} by columns that count it.
 *
 * <p>For an entity that is its key. A block that hands on the rows of its sources is counted by the
 * key of the entity it leads with, which is added to the block if it does not return it. A block
 * that <em>makes</em> its rows, because it groups, is {@code DISTINCT} or combines queries, must
 * not be given another column of its sources: it would group by it, or have other rows. {@code
 * count} gets a constant there, returned by every row: it is never null, so it counts rows, and 0
 * for a row an optional join did not find.
 */
public class IdentityRule {

    /** What the constant is called that a block returns so that its rows can be counted. */
    private static final String ROW_MARKER = "row_marker";

    private final LinkResolver resolver;
    private final Map<String, Source> blockIdToLeadingTableMap;
    private final Map<Object, RuleContext> iqlToContext;

    public IdentityRule(
            Map<String, Source> blockIdToLeadingTableMap,
            LinkResolver resolver,
            Map<Object, RuleContext> iqlToContext) {

        this.blockIdToLeadingTableMap = blockIdToLeadingTableMap;
        this.resolver = resolver;
        this.iqlToContext = iqlToContext;
    }

    public void apply(Query query) {

        Map<String, Block> blocks = Walker.apply(query, new BlockRegistryCollector());
        IdentityVisitor v =
                new IdentityVisitor(blockIdToLeadingTableMap, blocks, resolver, iqlToContext);
        new Walker().walk(query, v);
        // Only now: the walk iterates the lists that grow, a function's arguments for
        // count_distinct and the outputs of a block. Growing them during the visit raised a
        // ConcurrentModificationException -- found by running it, not by reading it.
        v.applyPending();
    }

    private static class IdentityVisitor implements Visitor {

        private final LinkResolver resolver;
        private final Map<String, Source> blockIdToLeadingSourceMap;
        private final Map<String, Block> blocks;
        private final BlockColumns blockColumns;
        private final Map<Object, RuleContext> iqlToContext;

        /** The constant added to a block, by the block's id. */
        private final Map<String, String> rowMarkers = new HashMap<>();

        public IdentityVisitor(
                Map<String, Source> blockIdToLeadingSourceMap,
                Map<String, Block> blocks,
                LinkResolver resolver,
                Map<Object, RuleContext> iqlToContext) {

            this.blockIdToLeadingSourceMap = blockIdToLeadingSourceMap;
            this.blocks = blocks;
            this.blockColumns = new BlockColumns(resolver, blocks::get);
            this.resolver = resolver;
            this.iqlToContext = iqlToContext;
        }

        /** Lists grow only after the walk; see {@link IdentityRule#apply}. */
        private final List<Runnable> pending = new ArrayList<>();

        void applyPending() {
            pending.forEach(Runnable::run);
            pending.clear();
        }

        @Override
        public boolean visit(Deque<Object> deque, Expression expression) {

            if (expression.getIdentity() != null) {
                Visitor.getNthElement(deque, 1)
                        .map(e -> e instanceof Function ? (Function) e : null)
                        .ifPresent(
                                f -> {
                                    Source table =
                                            Visitor.findSourceInParentSelect(
                                                    deque, expression.getIdentity());
                                    if (table == null) {
                                        // not bound by this select (unknown, or bound only
                                        // inside an EXISTS): left for the SchemaValidator
                                        return;
                                    }
                                    String alias = table.getAlias();

                                    if (makesRows(table.getName())
                                            && !returnsKey(table.getName())) {
                                        countRows(table, f, expression, alias);
                                        return;
                                    }

                                    if (missesKey(table)) {
                                        // left in place: the SchemaValidator says what is missing
                                        return;
                                    }

                                    enrichPkColumn(table, expression, alias, 1);

                                    // count_distinct asks how many *different* rows, and rows
                                    // differ by their whole
                                    // key. With one column it answered a different question: over
                                    // order_details,
                                    // keyed by (order_id, product_id), COUNT(DISTINCT order_id)
                                    // counted orders --
                                    // 830 where the truth is 2155, and nothing said so.
                                    //
                                    // count deliberately keeps the single column above: a key is
                                    // never null, so
                                    // counting one counts rows, and under an outer join it counts 0
                                    // for an unmatched
                                    // row where COUNT(*) would count 1.
                                    if ("count_distinct".equals(f.getFunc())) {
                                        for (int pos = 2; pos <= keyCount(table); pos++) {
                                            // Through the same method as the first column,
                                            // deliberately: it is the
                                            // one that follows a block to its leading source and
                                            // projects what the
                                            // outer query needs. A second implementation would have
                                            // to relearn that.
                                            Expression more = new Expression();
                                            more.setIdentity(expression.getIdentity());
                                            enrichPkColumn(table, more, alias, pos);
                                            Rules.inherit(iqlToContext, expression, more);
                                            pending.add(() -> f.getArguments().add(more));
                                        }
                                    }
                                });
            }

            return true;
        }

        /**
         * Whether a block makes rows of its own instead of handing on those of its sources. A
         * column added to it would change which rows it returns.
         */
        private boolean makesRows(String source) {
            Block block = blocks.get(source);
            if (block == null || block.getSet() == null) {
                return false;
            }
            Select select = block.getSet().getSelect();
            return select == null
                    || select.isDistinct()
                    || !select.getGroup().isEmpty()
                    || SqlQueryRenderer.collectOut(select).stream()
                            .anyMatch(o -> FunctionValidator.containsAggregate(o.getExpression()));
        }

        /**
         * Whether every row of the block carries the key of the entity it leads with. Not the
         * subtotals of a {@code ROLLUP}, which are null there, and not the other queries of a set.
         */
        private boolean returnsKey(String block) {
            Select select = blocks.get(block).getSet().getSelect();
            String entity = blockColumns.entity(block).orElse(null);
            if (select == null || select.isRollup() || entity == null) {
                return false;
            }
            List<String> key = rowKey(entity);
            return !key.isEmpty()
                    && key.stream().allMatch(c -> blockColumns.nameOf(block, c).isPresent());
        }

        private void countRows(Source source, Function f, Expression expression, String alias) {
            List<String> columns =
                    "count_distinct".equals(f.getFunc()) ? rowColumns(source.getName()) : List.of();
            if (columns.isEmpty()) {
                columns = List.of(rowMarker(source.getName()));
            }
            setField(expression, alias, columns.get(0));
            for (String column : columns.subList(1, columns.size())) {
                Expression more = new Expression();
                Rules.inherit(iqlToContext, expression, more);
                setField(more, alias, column);
                pending.add(() -> f.getArguments().add(more));
            }
        }

        /**
         * The columns that tell the rows of a block apart: what it groups by, else all it returns.
         * Empty for the single row of a total.
         */
        private List<String> rowColumns(String block) {
            return SqlQueryRenderer.collectOut(
                            SelectScopeCollector.getLeadingSelect(blocks.get(block).getSet()))
                    .stream()
                    .filter(o -> !FunctionValidator.containsAggregate(o.getExpression()))
                    .map(BlockColumns::name)
                    .filter(Objects::nonNull)
                    .toList();
        }

        /** The constant every row of the block returns, added to the block on first use. */
        private String rowMarker(String block) {
            return rowMarkers.computeIfAbsent(
                    block,
                    b -> {
                        String name =
                                blockColumns.freeName(b, ROW_MARKER, ROW_MARKER).orElse(ROW_MARKER);
                        pending.add(() -> mark(blocks.get(b).getSet(), name));
                        return name;
                    });
        }

        /** Every query of a set returns the same columns, so every one gets the constant. */
        private void mark(Set set, String name) {
            if (set.getSelect() == null) {
                mark(set.getLeft(), name);
                mark(set.getRight(), name);
                return;
            }
            Select select = set.getSelect();
            Expression one = new Expression();
            one.setNumber(BigInteger.ONE);
            Out out = new Out();
            out.setExpression(one);
            out.setHeader(name);
            // last, so that the columns of a set stay in line
            out.setIdx(
                    1
                            + SqlQueryRenderer.collectOut(select).stream()
                                    .mapToInt(Out::getIdx)
                                    .max()
                                    .orElse(0));
            Rules.inherit(iqlToContext, select.getStart(), out, one);
            select.getOut().add(out);
        }

        private void setField(Expression expression, String alias, String name) {
            Field field = new Field();
            field.setAlias(alias);
            field.setName(name);
            // The column exists because of this count(alias) -- it inherits its position.
            Rules.inherit(iqlToContext, expression, field);
            expression.setField(field);
            expression.setIdentity(null);
        }

        /**
         * The columns that tell the rows of an entity apart: its primary key, else its first unique
         * key over columns that are not null. Empty when the catalog states none.
         */
        private List<String> rowKey(String entity) {
            return resolver.getTableIdentifier(entity)
                    .flatMap(t -> Tables.find(resolver.getSchema(), t))
                    .flatMap(t -> Tables.identifying(t).stream().findFirst())
                    .orElse(List.of());
        }

        /**
         * Whether the rows of the source are those of an entity without a key, following a block to
         * its leading source.
         */
        private boolean missesKey(Source source) {
            Source blockSource = blockIdToLeadingSourceMap.get(source.getName());
            if (blockSource == null) {
                return rowKey(source.getName()).isEmpty();
            }
            // rows a block makes itself are counted by a marker and need no key
            return !makesRows(source.getName()) && missesKey(blockSource);
        }

        /** How many columns make up the source's key, following a block to its leading source. */
        private int keyCount(Source source) {
            Source blockSource = blockIdToLeadingSourceMap.get(source.getName());
            if (blockSource != null) {
                return keyCount(blockSource);
            }
            return rowKey(source.getName()).size();
        }

        private String enrichPkColumn(
                Source source, Expression expression, String tableAlias, int position) {
            Source blockSource = blockIdToLeadingSourceMap.get(source.getName());
            if (blockSource != null) {
                if (makesRows(source.getName()) && !returnsKey(source.getName())) {
                    // a block that hands on the rows of this one: they are counted here
                    String marker = rowMarker(source.getName());
                    setField(expression, tableAlias, marker);
                    return marker;
                }
                String column = enrichPkColumn(blockSource, expression, tableAlias, position);

                String h =
                        blockSource.getOut().stream()
                                .filter(
                                        o ->
                                                o.getHeader() != null
                                                        && o.getExpression().getField() != null
                                                        && o.getExpression()
                                                                .getField()
                                                                .getName()
                                                                .equals(column))
                                .map(o -> o.getHeader())
                                .findFirst()
                                .orElse(null);

                if (h != null) {
                    // renamed on the way, by this block or by one before it
                    if (expression.getField() != null) {
                        expression.getField().setName(h);
                    }
                    return h;
                } else {
                    String name = enrichBlocksource(source.getName(), blockSource, column);
                    if (expression.getField() != null) {
                        expression.getField().setName(name);
                    }
                    return name;
                }
            } else {

                // The key column at this position. count asks for the first only -- a key is never
                // null, so
                // counting
                // one column counts rows. count_distinct asks for every one of them, because two
                // rows differ
                // by their whole key: over order_details it is (order_id, product_id), and the
                // first column
                // alone answered 830 instead of 2155.
                List<String> key = rowKey(source.getName());
                String pkColumn = position <= key.size() ? key.get(position - 1) : null;

                // The key is read off the schema, but it is about to become a field of the query,
                // and the query speaks model names. The two coincide only while no attribute
                // declares a column override -- under the German model none of them coincide, and
                // this wrote order_id where the model says bestell_id. Converting here rather than
                // at the two uses below keeps the header match, the new field and the returned name
                // in one vocabulary.
                String col =
                        pkColumn == null
                                ? null
                                : resolver.getModelAttribute(source.getName(), pkColumn)
                                        .orElse(pkColumn);

                if (col != null) {

                    // the entity's own name for it, also when the query renames it in its FETCH:
                    // a block that returns it renamed is the caller's to follow
                    setField(expression, tableAlias, col);
                }

                return col;
            }
        }

        /**
         * Adds the key column to the block, unless it returns it already.
         *
         * @return the name the block returns it under: a numbered one where another column of the
         *     block has the name of the key, or the count would read that column
         */
        private String enrichBlocksource(String block, Source blockSource, String fieldName) {

            if (blockSource.getOut().stream()
                    .noneMatch(
                            out ->
                                    out.getExpression().getField() != null
                                            && out.getExpression()
                                                    .getField()
                                                    .getName()
                                                    .equals(fieldName))) {

                Field field = new Field();
                field.setAlias(blockSource.getAlias());
                field.setName(fieldName);
                Expression expression = new Expression();
                expression.setField(field);
                Out bout = new Out();
                bout.setExpression(expression);
                Optional<String> free =
                        blockColumns.freeName(
                                block,
                                fieldName,
                                blockColumns.sqlName(blockSource.getName(), fieldName));
                free.ifPresent(bout::setHeader);
                // The projection exists so the outer access sees the column: its origin is the
                // block source it is placed on.
                Rules.inherit(iqlToContext, blockSource, bout, expression, field);
                blockSource.getOut().add(bout);
                return free.orElse(fieldName);
            }
            return fieldName;
        }
    }
}
