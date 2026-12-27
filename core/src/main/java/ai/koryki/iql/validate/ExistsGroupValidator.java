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
package ai.koryki.iql.validate;

import ai.koryki.antlr.Range;
import ai.koryki.iql.Collector;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.Visitor;
import ai.koryki.iql.query.Exists;
import ai.koryki.iql.query.Function;
import ai.koryki.iql.query.Out;
import ai.koryki.iql.query.Select;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/**
 * No figure is grouped by an {@code EXISTS}, as in {@code FETCH case(EXISTS (c orders o), 'yes',
 * 'no') kind, count(c)}: it is asked for each row, and beside a figure there are no rows any more.
 *
 * <p>DuckDB, PostgreSQL, Oracle and Trino refuse it. MariaDB answers with one group that holds
 * every row, without an error. Inside the figure, {@code sum(case(EXISTS (c orders o), 1, 0))}, it
 * is asked before the rows are added up, and is fine.
 */
public class ExistsGroupValidator implements Visitor, Collector<List<Violation>> {

    /** The category: the query is wrong, on every database. */
    public static final String CATEGORY = "exists";

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;

    public ExistsGroupValidator(Map<Object, RuleContext> iqlToContext) {
        this.iqlToContext = iqlToContext;
    }

    @Override
    public boolean visit(Deque<Object> deque, Exists exists) {
        boolean fetched = false;
        // from the EXISTS outwards, up to the select it stands in
        for (Object around : deque) {
            if (around instanceof Function f && FunctionValidator.isAggregate(f)
                    || around instanceof Exists) {
                return true;
            }
            if (around instanceof Out) {
                fetched = true;
            } else if (around instanceof Select select) {
                if (fetched && hasFigure(select)) {
                    violations.add(
                            new Violation(
                                    CATEGORY,
                                    exists,
                                    Range.of(iqlToContext, exists),
                                    "a figure cannot be grouped by EXISTS: fetch it under a name in"
                                            + " a query of WITH, one row for each "
                                            + exists.getParent()
                                            + ", and group by that name in the next one"));
                }
                return true;
            }
        }
        return true;
    }

    private static boolean hasFigure(Select select) {
        return SqlQueryRenderer.collectOut(select).stream()
                .anyMatch(o -> FunctionValidator.containsAggregate(o.getExpression()));
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }
}
