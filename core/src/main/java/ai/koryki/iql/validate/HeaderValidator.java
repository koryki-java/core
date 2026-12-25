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
import ai.koryki.iql.BlockColumns;
import ai.koryki.iql.Collector;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.Visitor;
import ai.koryki.iql.query.Block;
import ai.koryki.iql.query.Out;
import ai.koryki.iql.query.Select;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/**
 * A name stands once in a {@code FETCH}. {@code FETCH i.category a, i.brand a} was accepted, and
 * the result had two columns and one heading; from a query block, {@code x.a} was the one column
 * under the heading of the other. Some databases refuse the block, DuckDB answers.
 *
 * <p>The branches of a set operation have a {@code FETCH} each, and the same names in all of them
 * are the normal case.
 *
 * <p>A column without a header is named after what it reads only where that name is used, in a
 * query block: there {@code FETCH i.brand, i.category brand} is refused. In the final {@code FETCH}
 * two columns {@code o.name, c.name} stay apart by their labels.
 */
public class HeaderValidator implements Visitor, Collector<List<Violation>> {

    /** The category: the query is wrong, on every database. */
    public static final String CATEGORY = "header";

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;

    public HeaderValidator(Map<Object, RuleContext> iqlToContext) {
        this.iqlToContext = iqlToContext;
    }

    @Override
    public boolean visit(Deque<Object> deque, Select select) {
        Map<String, Out> seen = new HashMap<>();
        for (Out out : SqlQueryRenderer.collectOut(select)) {
            if (out.getHeader() != null && seen.putIfAbsent(out.getHeader(), out) != null) {
                report(out, out.getHeader());
            }
        }
        return true;
    }

    @Override
    public boolean visit(Deque<Object> deque, Block block) {
        if (block.getSet() == null) {
            return true;
        }
        // the first branch: it names the columns of the block
        Map<String, Out> seen = new HashMap<>();
        for (Out out : SqlQueryRenderer.collectOut(block)) {
            String name = BlockColumns.name(out);
            Out first = name == null ? null : seen.putIfAbsent(name, out);
            // two written headers are reported at their select
            if (first != null && (first.getHeader() == null || out.getHeader() == null)) {
                report(out, name);
            }
        }
        return true;
    }

    private void report(Out out, String name) {
        violations.add(
                new Violation(
                        CATEGORY,
                        out,
                        Range.of(iqlToContext, out),
                        "duplicate header '"
                                + name
                                + "' in this FETCH: give each column a name of its own"));
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }
}
