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
import ai.koryki.iql.query.Expression;
import ai.koryki.iql.query.Select;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/**
 * A {@code FIND} used as a value, {@code x.a IN (FIND ...)} or {@code x.a = (FIND ...)}, returns
 * exactly one column. Without {@code FETCH} it was written as {@code SELECT 1}, so the comparison
 * was made with the number 1 and the query answered wrongly without an error; more than one column
 * is refused by the database, for SQL the author never wrote.
 *
 * <p>{@code EXISTS (...)} is no value and needs no columns; it is not an expression and not seen
 * here.
 */
public class SubqueryColumnValidator implements Visitor, Collector<List<Violation>> {

    /** The category: the query is wrong, on every database. */
    public static final String CATEGORY = "subquery";

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;

    public SubqueryColumnValidator(Map<Object, RuleContext> iqlToContext) {
        this.iqlToContext = iqlToContext;
    }

    @Override
    public boolean visit(Deque<Object> deque, Expression expression) {
        Select select = expression.getSelect();
        if (select == null) {
            return true;
        }
        int columns = SqlQueryRenderer.collectOut(select).size();
        if (columns != 1) {
            violations.add(
                    new Violation(
                            CATEGORY,
                            select,
                            Range.of(iqlToContext, select),
                            columns == 0
                                    ? "a FIND used as a value needs FETCH with one column: add"
                                            + " FETCH "
                                            + select.getStart().getAlias()
                                            + ".<column> inside the parentheses"
                                    : "a FIND used as a value returns one column, this one returns "
                                            + columns));
        }
        return true;
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }
}
