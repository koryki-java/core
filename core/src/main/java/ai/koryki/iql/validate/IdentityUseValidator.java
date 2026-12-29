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

import ai.koryki.antlr.Message;
import ai.koryki.antlr.Range;
import ai.koryki.iql.Collector;
import ai.koryki.iql.Visitor;
import ai.koryki.iql.query.Expression;
import ai.koryki.iql.query.Function;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.antlr.v4.runtime.RuleContext;

/** An entity used where a value belongs. */
public class IdentityUseValidator implements Visitor, Collector<List<Violation>> {

    public static final String IDENTITY = "identity";

    /**
     * The two functions an entity is a sensible argument to. {@code count} keeps one key column on
     * purpose (a key is never null, so counting it counts rows — and under an outer join it counts
     * 0 for an unmatched row where {@code COUNT(*)} would count 1); {@code count_distinct} takes
     * all of them, because distinct rows are distinct key combinations.
     */
    private static final Set<String> COUNTING = Set.of("count", "count_distinct");

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;

    public IdentityUseValidator(Map<Object, RuleContext> iqlToContext) {
        this.iqlToContext = iqlToContext;
    }

    @Override
    public boolean visit(Deque<Object> deque, Expression expression) {
        if (expression.getIdentity() == null) {
            return true;
        }
        Function parent =
                Visitor.getNthElement(deque, 1)
                        .map(e -> e instanceof Function f ? f : null)
                        .orElse(null);

        if (parent == null) {
            violations.add(
                    new Violation(
                            IDENTITY,
                            expression,
                            Range.of(iqlToContext, expression),
                            Message.of("entity.no-value", expression.getIdentity())));
            return true;
        }
        if (!COUNTING.contains(parent.getFunc())) {
            violations.add(
                    new Violation(
                            IDENTITY,
                            parent,
                            Range.of(iqlToContext, parent),
                            Message.of(
                                    "entity.argument",
                                    parent.getFunc(),
                                    expression.getIdentity())));
        }
        return true;
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }
}
