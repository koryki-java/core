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

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.antlr.Range;
import ai.koryki.antlr.RangeException;
import ai.koryki.catalog.schema.Relation;
import ai.koryki.iql.BlockColumns;
import ai.koryki.iql.BlockRegistryCollector;
import ai.koryki.iql.Identifier;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.Walker;
import ai.koryki.iql.query.*;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/** Add OUT-Expressions for Join-Columns, references by other queries. */
public class InferJoinColumnsToBlockRule {

    private final LinkResolver resolver;
    private final Query query;
    private final Map<String, Source> blockIdToLeadingTableMap;
    private final Map<Object, RuleContext> iqlToContext;
    private final BlockColumns blockColumns;

    public InferJoinColumnsToBlockRule(
            Query query,
            LinkResolver resolver,
            Map<String, Source> blockIdToLeadingTableMap,
            Map<Object, RuleContext> iqlToContext) {
        this.query = query;
        this.resolver = resolver;
        this.blockIdToLeadingTableMap = blockIdToLeadingTableMap;
        this.iqlToContext = iqlToContext;
        Map<String, Block> blocks = Walker.apply(query, new BlockRegistryCollector());
        this.blockColumns = new BlockColumns(resolver, blocks::get);
    }

    public void apply() {
        apply(query);
    }

    private void apply(Query query) {

        query.getBlock().forEach(b -> apply(b));
        apply(null, query.getSet());
    }

    private void apply(Block block) {
        apply(block, block.getSet());
    }

    private void apply(Block block, Set set) {
        if (set.getOperator() != null) {
            apply(block, set.getLeft());
            apply(block, set.getRight());
        } else {
            apply(block, set.getSelect());
        }
    }

    private void apply(Block block, Select select) {

        apply(block, select.getStart(), select.getJoin());
    }

    protected void apply(Block block, Source left, List<Join> join) {

        for (Join j : join) {
            joinColumns(block, left, j);
            apply(block, j.getSource(), j.getJoin());
        }
    }

    private void joinColumns(Block block, Source left, Join join) {

        String msg = left.getName() + (left.getAlias() != null ? " " + left.getAlias() : "");
        String crit = join.getCrit();
        Source right = join.getSource();
        // A list made into rows is joined by what its call is given: no columns to add to a block.
        if (right != null
                && right.getCall() == null
                && left.getCall() == null
                && join.getKind() != ai.koryki.iql.query.JoinKind.CROSS) {
            // boolean invers = join.isInvers();
            // An explicit join carries no criterion, and its direction is fixed by what the
            // author wrote -- there is nothing to invert.
            boolean invers = join.getColumns() == null && resolver.isInverse(join.getCrit());

            Source start = invers ? right : left;
            Source end = invers ? left : right;

            joinColumns(block, start, end, crit, msg, right, join.getColumns());
        }
    }

    private void joinColumns(
            Block block,
            Source start,
            Source end,
            String crit,
            String msg,
            Source right,
            ai.koryki.iql.query.JoinColumns explicit) {
        String startEntity = entity(start, msg, crit, right);
        String endEntity = entity(end, msg, crit, right);

        if (explicit != null) {
            // Written-out columns are the criterion; nothing to look up.
            enhance(block, start, startEntity, toProject(start, startEntity, explicit.left()));
            enhance(block, end, endEntity, toProject(end, endEntity, explicit.right()));
            return;
        }

        Relation r =
                resolver.findRelation(
                                Range.of(iqlToContext, start),
                                Identifier.normal(Identifier.lowercase, startEntity),
                                Identifier.normal(Identifier.lowercase, endEntity),
                                crit)
                        .orElseThrow(
                                () ->
                                        new KorykiaiException(
                                                msg + " " + crit + " " + right.getName()));

        if (r.getCondition() != null
                && (!resolver.isEntity(start.getName()) || !resolver.isEntity(end.getName()))) {
            throw new KorykiaiException(
                    "relation "
                            + r.getName()
                            + " has a condition and joins a block: only entities can be joined"
                            + " that way");
        }
        enhance(block, start, startEntity, r.getStartColumns());
        enhance(block, end, endEntity, r.getEndColumns());
    }

    private String entity(Source source, String msg, String crit, Source right) {
        return blockColumns
                .entity(source.getName())
                .orElseThrow(() -> new KorykiaiException(msg + " " + crit + " " + right.getName()));
    }

    /**
     * The written-out columns a block still has to return: those it does not return under the name
     * that was written, but that its entity has. A name neither of them knows is left out, for
     * {@code SchemaValidator} to report where it was written.
     */
    private List<String> toProject(Source source, String entity, List<String> columns) {
        return columns.stream()
                .filter(c -> !blockColumns.returns(source.getName(), c))
                .flatMap(c -> blockColumns.columnOf(entity, c).stream())
                .toList();
    }

    /**
     * Has the block {@code source} names return {@code cols} of its entity; no-op for an entity.
     */
    private void enhance(Block block, Source source, String entity, List<String> cols) {
        String id = source.getName();
        if (resolver.isEntity(id)) {
            return;
        }
        List<String> missing =
                cols.stream().filter(c -> blockColumns.nameOf(id, c).isEmpty()).toList();
        if (missing.isEmpty()) {
            return;
        }
        Source leading = blockIdToLeadingTableMap.get(id);
        if (!resolver.isEntity(leading.getName())) {
            // Adding the column to every block in between would change what they group by.
            throw new RangeException(
                    Range.of(iqlToContext, source),
                    "block '"
                            + id
                            + "' does not return "
                            + String.join(
                                    ", ", missing.stream().map(c -> modelName(entity, c)).toList())
                            + " of "
                            + entity
                            + ", which the join compares: add it to the FETCH of the block");
        }
        enhanceReferencedBlock(block, id, leading, missing);
    }

    private String modelName(String entity, String column) {
        return resolver.getModelAttribute(entity, column).orElse(column);
    }

    /**
     * Adds {@code cols} to whichever block must project them so the join in front of this method
     * can select them: {@code block}'s own {@link Set} -- every branch of it, not just the one
     * being visited -- when {@code referencedBlockId} names {@code block} itself (a recursive
     * self-reference, where every branch of a {@code UNION} must agree on one output shape), or
     * directly onto {@code leadingSource} -- the leading source of whichever <em>other</em>,
     * already-declared block {@code referencedBlockId} names -- when it is a sibling reference.
     *
     * <p>Before this distinction existed, every non-entity reference inside a block's own body was
     * treated as that block referencing itself, which is only true for actual recursion: a block
     * chained onto an earlier sibling had the join column added to its <em>own</em> leading source
     * instead of the sibling's, so the sibling's CTE never projected it and rendering failed with
     * {@code missing joinColumn}.
     */
    private void enhanceReferencedBlock(
            Block block, String referencedBlockId, Source leadingSource, List<String> cols) {
        // decided once, before the first column is added: every branch of a set needs the same
        Map<String, String> headers = new HashMap<>();
        for (String c : cols) {
            blockColumns
                    .freeName(referencedBlockId, attributeName(leadingSource, c), c)
                    .ifPresent(h -> headers.put(c, h));
        }
        if (block != null && referencedBlockId.equals(block.getId())) {
            enhanceOut(block.getSet(), cols, headers);
        } else {
            enhanceOut(leadingSource, cols, headers);
        }
    }

    private void enhanceOut(Set set, List<String> cols, Map<String, String> headers) {
        if (set.getSelect() != null) {
            enhanceOut(set.getSelect().getStart(), cols, headers);
        } else {
            enhanceOut(set.getLeft(), cols, headers);
            enhanceOut(set.getRight(), cols, headers);
        }
    }

    /**
     * @param headers by column the header it needs because the block returns another column of that
     *     name: with two of one name a database refuses the query or picks one
     */
    private void enhanceOut(Source table, List<String> cols, Map<String, String> headers) {
        for (String c : cols) {
            String name = attributeName(table, c);
            if (!hasOut(table, name)) {
                Out out = createOut(table, name);
                out.setHeader(headers.get(c));
                // The join column exists because of this source -- it inherits its position, so a
                // validator can point at the written text instead of at nothing.
                Rules.inherit(
                        iqlToContext,
                        table,
                        out,
                        out.getExpression(),
                        out.getExpression().getField());
                table.getOut().add(out);
            }
        }
    }

    private static Out createOut(Source table, String c) {
        Out out = new Out();
        Field col = new Field();
        col.setAlias(table.getAlias());
        col.setName(c);
        Expression e = new Expression();
        e.setField(col);
        out.setExpression(e);
        return out;
    }

    /**
     * The name the model gives a physical column of this source's entity.
     *
     * <p>A {@link Relation} names physical columns, a query names model attributes, and the two
     * part company wherever an attribute declares a {@code column} override -- which is every
     * attribute of the German northwind model. Comparing the two directly made {@link #hasOut} miss
     * a column the block already projects, so the block projected it a second time: the German
     * rendering of {@code block_join} grew a bare {@code o.customer_id} beside the {@code
     * o.customer_id AS i} that was already there. It also made {@link #createOut} synthesize a
     * field under a name the model does not carry, which the schema validator is right to reject
     * once only model names count.
     *
     * <p>Falls back to the column itself when the source is not an entity (a block) or no attribute
     * maps to it -- there the column name is the best name available, and it is what this rule used
     * throughout before.
     */
    private String attributeName(Source table, String column) {
        return resolver.getModelAttribute(table.getName(), column).orElse(column);
    }

    private boolean hasOut(Source t, String column) {

        return t.getOut().stream()
                .filter(c -> c.getExpression().getField() != null)
                .map(o -> o.getExpression().getField())
                .anyMatch(c -> c.getName().equals(column));
    }
}
