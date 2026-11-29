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
package ai.koryki.iql.functions;

import ai.koryki.iql.SqlDialect;
import ai.koryki.iql.SqlSelectRenderer;
import ai.koryki.iql.query.Function;

/**
 * {@code now()}, {@code clock_now()} and {@code today()}: the current moment <em>as a wall-clock in
 * the model zone</em> (docs/TEMPORAL.md, "The current time").
 *
 * <p>These used to be a static {@code CURRENT_TIMESTAMP} / {@code CURRENT_DATE} template, which
 * leaves the zone to whichever session runs the query: the database server's zone, the driver's, or
 * the one a connection pool happens to hand out. A model zone of {@code Pacific/Kiritimati}
 * (UTC+14) and one of {@code Pacific/Pago_Pago} (UTC-11) are 25 hours apart, so they disagree about
 * the date for most of every day — and a template cannot say which one the model asked for. The
 * renderer's model zone is only known at render time, hence a {@link #renderBody} override that
 * reads the instant through {@link SqlDialect#instantToWallClock}. The result is a plain TIMESTAMP
 * (or DATE) carrying no zone, so it also reads back the same whatever the JVM zone is.
 */
public class CurrentTimeFunctionDefinition extends FunctionDefinition {

    /** What the function returns. */
    public enum Kind {
        /** The statement timestamp: constant over one statement. */
        NOW,
        /** The clock at the moment of the call. */
        CLOCK_NOW,
        /** The calendar day, in the model zone. */
        TODAY
    }

    private final Kind kind;

    public CurrentTimeFunctionDefinition(String name, ReturnTypeInference returns, Kind kind) {
        super(name, returns);
        this.kind = kind;
        args();
    }

    @Override
    protected String renderBody(SqlSelectRenderer renderer, Function function, int indent) {
        SqlDialect dialect = renderer.getDialect();
        return switch (kind) {
            case TODAY -> dialect.currentDate(renderer.getModelZone());
            case NOW ->
                    dialect.instantToWallClock(
                            dialect.currentInstant(true), renderer.getModelZone());
            case CLOCK_NOW ->
                    dialect.instantToWallClock(
                            dialect.currentInstant(false), renderer.getModelZone());
        };
    }
}
