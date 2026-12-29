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
import ai.koryki.iql.query.Block;
import ai.koryki.iql.query.UnaryLogicalExpression;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/** A placeholder that is still a placeholder when the query is analysed. */
public class PlaceholderValidator implements Visitor, Collector<List<Violation>> {

    /**
     * Category of this violation. Its own, not {@code "schema"} or {@code "function"}: an unbound
     * placeholder does not say the query is wrong — the same text becomes a valid query once the
     * caller supplies the value. A caller that knows how to bind can act on the category.
     */
    public static final String PLACEHOLDER = "placeholder";

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;

    public PlaceholderValidator(Map<Object, RuleContext> iqlToContext) {
        this.iqlToContext = iqlToContext;
    }

    @Override
    public boolean visit(Deque<Object> deque, UnaryLogicalExpression expression) {
        if (expression.getPlaceholder() != null) {
            violations.add(
                    new Violation(
                            PLACEHOLDER,
                            expression,
                            Range.of(iqlToContext, expression),
                            Message.of("placeholder.value", expression.getPlaceholder())));
        }
        return true;
    }

    @Override
    public boolean visit(Deque<Object> deque, Block block) {
        if (block.getPlaceholder() != null) {
            violations.add(
                    new Violation(
                            PLACEHOLDER,
                            block,
                            Range.of(iqlToContext, block),
                            Message.of(
                                    "placeholder.block", block.getId(), block.getPlaceholder())));
        }
        return true;
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }
}
