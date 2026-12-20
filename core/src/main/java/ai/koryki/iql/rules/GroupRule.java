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

import ai.koryki.iql.Collector;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.Visitor;
import ai.koryki.iql.Walker;
import ai.koryki.iql.query.*;
import ai.koryki.iql.validate.FunctionValidator;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.antlr.v4.runtime.RuleContext;

/** Add GROUP-Expression, if aggregates are present. */
public class GroupRule {

    private final Query query;
    private final Map<Object, RuleContext> iqlToContext;

    public GroupRule(Query query, Map<Object, RuleContext> iqlToContext) {

        this.query = query;
        this.iqlToContext = iqlToContext;
    }

    public void apply() {

        GroupVisitor v = new GroupVisitor(iqlToContext);
        new Walker().walk(query, v);
    }

    private static class GroupVisitor implements Visitor {

        private final Map<Object, RuleContext> iqlToContext;

        public GroupVisitor(Map<Object, RuleContext> iqlToContext) {

            this.iqlToContext = iqlToContext;
        }

        @Override
        public boolean visit(Deque<Object> deque, Select select) {
            apply(select);
            return true;
        }

        private void apply(Select select) {

            List<Out> list = SqlQueryRenderer.collectOut(select);
            if (hasAggregate(list) || hasHaving(select)) {

                Set<String> aliases = aliasesOf(select);

                list.forEach(
                        o -> {
                            // windowed expressions are neither aggregates nor legal GROUP BY keys:
                            // they evaluate after grouping and SQL forbids them in the GROUP BY
                            // clause
                            if (!isAggregate(o)
                                    && !FunctionValidator.containsWindow(o.getExpression())
                                    && readsRow(o.getExpression(), aliases)) {

                                Group g = new Group();
                                g.setIdx(o.getIdx());
                                g.setExpression(o.getExpression());
                                // The GROUP BY entry arises from exactly this FETCH expression.
                                Rules.inherit(iqlToContext, o.getExpression(), g);
                                select.getGroup().add(g);
                            }
                        });
            }
        }

        private static boolean hasHaving(Select select) {

            if (select.getHaving() != null) {
                return true;
            }
            if (hasHaving(select.getStart())) {
                return true;
            }

            return select.getJoin().stream().anyMatch(GroupVisitor::hasHaving);
        }

        private static boolean hasHaving(Source table) {
            return table.getHaving() != null;
        }

        private static boolean hasHaving(Join join) {

            if (join.getSource() != null && hasHaving(join.getSource())) {
                return true;
            }
            return join.getJoin().stream().anyMatch(GroupVisitor::hasHaving);
        }

        private static boolean hasAggregate(List<Out> list) {

            return list.stream().anyMatch(o -> isAggregate(o));
        }
    }

    /** The aliases this select binds: its start source and every source joined to it. */
    private static Set<String> aliasesOf(Select select) {
        Set<String> aliases = new HashSet<>();
        addAlias(aliases, select.getStart());
        select.getJoin().forEach(j -> addAliases(aliases, j));
        return aliases;
    }

    private static void addAliases(Set<String> aliases, Join join) {
        addAlias(aliases, join.getSource());
        join.getJoin().forEach(j -> addAliases(aliases, j));
    }

    private static void addAlias(Set<String> aliases, Source source) {
        if (source != null && source.getAlias() != null) {
            aliases.add(source.getAlias());
        }
    }

    /**
     * Whether {@code expression} reads a column of the select's own rows, and so is a grouping key.
     *
     * <p>One that reads none - a constant ({@code 0}, {@code 'x'}), an expression of constants, an
     * uncorrelated scalar subquery - has one value for the whole result and groups nothing. Put
     * into GROUP BY it does harm: an integer literal there is a column position to DuckDB and
     * PostgreSQL ({@code GROUP BY 0} fails, {@code GROUP BY 2} silently groups by the second
     * column), and any non-empty GROUP BY turns "an aggregate over no rows is one row" into no row
     * at all.
     *
     * <p>Conservative: a field without an alias, or with one this select binds and no subquery
     * inside the expression re-binds, counts as reading the row. A correlated subquery therefore
     * still groups.
     */
    static boolean readsRow(Expression expression, Set<String> aliases) {
        Set<String> inner = new HashSet<>();
        List<String> read = new ArrayList<>();
        Walker.apply(
                expression,
                new Collector<Void>() {
                    @Override
                    public Void collect() {
                        return null;
                    }

                    @Override
                    public boolean visit(Deque<Object> deque, Source source) {
                        if (source.getAlias() != null) {
                            inner.add(source.getAlias());
                        }
                        return true;
                    }

                    @Override
                    public boolean visit(Deque<Object> deque, Field field) {
                        read.add(field.getAlias());
                        return true;
                    }
                });
        return read.stream()
                .anyMatch(a -> a == null || (aliases.contains(a) && !inner.contains(a)));
    }

    private static boolean isAggregate(Out o) {
        return FunctionValidator.containsAggregate(o.getExpression());
    }
}
