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
import ai.koryki.iql.query.Query;
import ai.koryki.iql.query.Select;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/**
 * The last {@code FIND} of a query, the one whose rows are the answer, says in {@code FETCH} which
 * columns it returns. Without it the query was written as {@code SELECT 1} and answered with a 1
 * for each row, without an error.
 *
 * <p>A query block may leave it out: {@code WITH b AS (FIND orders o) FIND b x FETCH count(x)} adds
 * the key it needs. Where only some branches of a {@code UNION} have no {@code FETCH}, {@link
 * SetOperationValidator} reports the number of columns.
 */
public class ResultColumnValidator implements Visitor, Collector<List<Violation>> {

    /** The category: the query is wrong, on every database. */
    public static final String CATEGORY = "fetch";

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;

    public ResultColumnValidator(Map<Object, RuleContext> iqlToContext) {
        this.iqlToContext = iqlToContext;
    }

    @Override
    public boolean visit(Deque<Object> deque, Query query) {
        if (query.getSet() == null || !SqlQueryRenderer.collectOut(query).isEmpty()) {
            return true;
        }
        Select select = SqlQueryRenderer.select(query);
        String alias = select.getStart().getAlias();
        violations.add(
                new Violation(
                        CATEGORY,
                        select,
                        Range.of(iqlToContext, select),
                        "the query returns no columns: add FETCH "
                                + (alias == null ? "" : alias + ".")
                                + "<column> after its last FIND"
                                + (query.getSet().getOperator() == null
                                        ? ""
                                        : ", with the same columns in every branch")));
        return true;
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }
}
