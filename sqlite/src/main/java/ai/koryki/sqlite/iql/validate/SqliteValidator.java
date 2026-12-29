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
package ai.koryki.sqlite.iql.validate;

import ai.koryki.antlr.Message;
import ai.koryki.antlr.Range;
import ai.koryki.catalog.types.WallClockEncoding;
import ai.koryki.iql.Collector;
import ai.koryki.iql.IQLVisibilityContext;
import ai.koryki.iql.Visitor;
import ai.koryki.iql.query.Exists;
import ai.koryki.iql.query.Expression;
import ai.koryki.iql.query.Select;
import ai.koryki.iql.typing.ExpressionTypeResolver;
import ai.koryki.iql.validate.Violation;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/**
 * SQLite-specific validation — the dialect analogue of the core validators, a {@link Collector} run
 * via {@code Walker.apply}. It rejects constructs SQLite cannot express, so a query fails with a
 * located {@link Violation} instead of an opaque runtime error from the driver.
 */
public class SqliteValidator implements Visitor, Collector<List<Violation>> {

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;
    private final ai.koryki.iql.validate.ValidationContext context;

    private final Deque<IQLVisibilityContext> scopes = new ArrayDeque<>();

    public SqliteValidator(ai.koryki.iql.validate.ValidationContext context) {
        this.context = context;
        this.iqlToContext = context.iqlToContext();
    }

    /**
     * A wall-clock(zone) column carries a naive value plus the zone it was written in, so reading
     * it means converting that zone to the model zone — {@code CONVERT_TZ}, {@code AT TIME ZONE}
     * and their kin. SQLite ships no time-zone database at all, and its {@code 'localtime'}
     * modifier follows the machine's setting rather than a named zone, so the conversion has no
     * expression here. The other seven dialects all implement it.
     */
    @Override
    public boolean visit(Deque<Object> deque, Expression expression) {
        if (expression.getField() == null || scopes.isEmpty()) {
            return true;
        }
        var type = resolveOrNull(expression);
        if (type != null && type.getTypeEncoding() instanceof WallClockEncoding wc) {
            violations.add(
                    new Violation(
                            Violation.UNSUPPORTED,
                            expression,
                            Range.of(iqlToContext, expression),
                            Message.of(
                                    "sqlite.wall-clock",
                                    expression.getField().getName(),
                                    wc.getZone().getId())));
        }
        return true;
    }

    /** Best-effort: a field that cannot be typed is not this rule's business. */
    private ai.koryki.catalog.types.TypeDescriptor resolveOrNull(Expression expression) {
        try {
            return new ExpressionTypeResolver(
                            context.resolver(), scopes.peek(), context.functions())
                    .resolve(expression);
        } catch (RuntimeException unresolved) {
            return null;
        }
    }

    @Override
    public boolean visit(Deque<Object> deque, Exists exists) {
        scopes.push(scope().child(exists));
        return true;
    }

    @Override
    public void leave(Exists exists) {
        if (!scopes.isEmpty()) {
            scopes.pop();
        }
    }

    @Override
    public void leave(Select select) {
        if (!scopes.isEmpty()) {
            scopes.pop();
        }
    }

    private IQLVisibilityContext scope() {
        return scopes.isEmpty() ? context.visibility() : scopes.peek();
    }

    @Override
    public boolean visit(Deque<Object> deque, Select select) {
        scopes.push(scope().child(select));
        if (select.isRollup()) {
            violations.add(
                    new Violation(
                            Violation.UNSUPPORTED,
                            select,
                            Range.of(iqlToContext, select),
                            Message.of("sqlite.rollup")));
        }
        return true;
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }
}
