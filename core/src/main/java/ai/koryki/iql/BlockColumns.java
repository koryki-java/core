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
package ai.koryki.iql;

import ai.koryki.iql.query.Block;
import ai.koryki.iql.query.Field;
import ai.koryki.iql.query.Out;
import ai.koryki.iql.query.Select;
import ai.koryki.iql.query.Source;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * What a join to a query block can compare: the columns the block returns, and behind them the
 * columns of the entity it leads with.
 *
 * <p>Written-out columns ({@code x b y [country]}) name what the block returns, whichever of its
 * sources that comes from. A link ({@code VIA name}) is declared between entities, so it needs the
 * entity a block leads with, also when other blocks lie between the two, and the name under which
 * the block returns that entity's column.
 *
 * <p>One place for these questions, because the rule that adds join columns to a block, the
 * validator and the renderer must answer them alike.
 */
public class BlockColumns {

    private final LinkResolver resolver;
    private final Function<String, Block> blocks;

    /**
     * @param blocks the block of an id, or {@code null} if there is none
     */
    public BlockColumns(LinkResolver resolver, Function<String, Block> blocks) {
        this.resolver = resolver;
        this.blocks = blocks;
    }

    /** The source a block leads with; empty if this is no block, or one without a query. */
    public Optional<Source> leading(String source) {
        if (resolver.isEntity(source)) {
            return Optional.empty();
        }
        Block block = blocks.apply(source);
        return block == null || block.getSet() == null
                ? Optional.empty()
                : Optional.ofNullable(SelectScopeCollector.getLeading(block.getSet()));
    }

    /**
     * The entity behind a source: itself, or the one its block leads with, through any number of
     * blocks. Empty when there is none.
     */
    public Optional<String> entity(String source) {
        return entity(source, s -> leading(s).orElse(null), resolver);
    }

    /** As {@link #entity(String)}, for a caller that has the leading sources at hand. */
    public static Optional<String> entity(
            String source, Function<String, Source> leading, LinkResolver resolver) {
        Set<String> seen = new HashSet<>();
        String name = source;
        while (name != null && seen.add(name)) {
            if (resolver.isEntity(name)) {
                return Optional.of(name);
            }
            Source next = leading.apply(name);
            name = next == null ? null : next.getName();
        }
        return Optional.empty();
    }

    /** The columns a block returns, by the names the query around it uses. */
    public List<String> names(String block) {
        Block b = blocks.apply(block);
        if (b == null || b.getSet() == null) {
            return List.of();
        }
        return SqlQueryRenderer.collectOut(SelectScopeCollector.getLeadingSelect(b.getSet()))
                .stream()
                .map(BlockColumns::name)
                .filter(n -> n != null)
                .toList();
    }

    /**
     * The column of an entity a join to its block means, as the database names it: by the name of
     * the model, or by the database's own for a column the model has. Empty if it has neither.
     */
    public Optional<String> columnOf(String entity, String written) {
        return resolver.getDialectColumn(entity, written)
                .or(() -> resolver.getModelAttribute(entity, written).map(a -> written));
    }

    /**
     * A name for a column added to a block: {@code name}, or a numbered one if the block returns
     * that already, in the query or in the SQL.
     *
     * @param column what the column is called in the SQL if it is given no header
     * @return empty if the column needs no header
     */
    public Optional<String> freeName(String block, String name, String column) {
        Set<String> taken = new HashSet<>();
        for (String n : names(block)) {
            taken.add(n);
            taken.add(sqlName(block, n));
        }
        if (!taken.contains(name) && !taken.contains(column)) {
            return Optional.empty();
        }
        int n = 2;
        while (taken.contains(name + "_" + n)) {
            n++;
        }
        return Optional.of(name + "_" + n);
    }

    /** Whether {@code source} is a block that returns a column of this name. */
    public boolean returns(String source, String column) {
        return !resolver.isEntity(source) && names(source).contains(column);
    }

    /**
     * The name under which a block returns a column of the entity it leads with. Only the leading
     * source counts: the same column of another source of the block has other values.
     *
     * @param column the column as the database names it
     */
    public Optional<String> nameOf(String block, String column) {
        return nameOf(block, column, new HashSet<>());
    }

    private Optional<String> nameOf(String block, String column, Set<String> seen) {
        Source source = leading(block).orElse(null);
        if (source == null || !seen.add(block)) {
            return Optional.empty();
        }
        // what the leading source itself calls the column: a block by its own output
        Optional<String> inner =
                resolver.isEntity(source.getName())
                        ? Optional.of(column)
                        : nameOf(source.getName(), column, seen);
        return inner.flatMap(
                c ->
                        source.getOut().stream()
                                .filter(o -> o.getExpression().getField() != null)
                                .filter(o -> c.equals(columnOf(source, o)))
                                .map(BlockColumns::name)
                                .findFirst());
    }

    /**
     * What a column is called in the SQL: of an entity the name the database knows it by, of a
     * block the header its FETCH gives it, and without a header what the column behind it is
     * called. The definition of a block and every reference to it have to agree on this.
     */
    public String sqlName(String source, String column) {
        return sqlName(source, column, new HashSet<>());
    }

    private String sqlName(String source, String column, Set<String> seen) {
        if (source == null) {
            return column;
        }
        Block block = resolver.isEntity(source) ? null : blocks.apply(source);
        if (block == null || block.getSet() == null || !seen.add(source)) {
            return resolver.getDialectColumn(source, column).orElse(column);
        }
        Select select = SelectScopeCollector.getLeadingSelect(block.getSet());
        for (Out out : SqlQueryRenderer.collectOut(select)) {
            if (column.equals(name(out))) {
                if (out.getHeader() != null) {
                    return column;
                }
                Field field = out.getExpression().getField();
                Source inner = Visitor.findSourceInSelect(select, field.getAlias());
                return inner == null ? column : sqlName(inner.getName(), field.getName(), seen);
            }
        }
        // a column the block returns under another name, called as the entity it leads with does
        return resolver.getDialectColumn(select.getStart().getName(), column).orElse(column);
    }

    private String columnOf(Source source, Out out) {
        String field = out.getExpression().getField().getName();
        return resolver.isEntity(source.getName())
                ? resolver.getDialectColumn(source.getName(), field).orElse(field)
                : field;
    }

    /**
     * The name of an output: its header, else the column it reads; null for a nameless expression.
     */
    public static String name(Out out) {
        if (out.getHeader() != null) {
            return out.getHeader();
        }
        Field field = out.getExpression().getField();
        return field == null ? null : field.getName();
    }
}
