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
 */
public class CurrentTimeFunctionDefinition extends FunctionDefinition {

    public enum Kind {
        /** The statement timestamp: constant over one statement. */
        NOW,
        /** The clock at the moment of the call. */
        CLOCK_NOW,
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
