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
package ai.koryki.jdbc;

import java.util.List;

/**
 * What is known about a result before a row is read: its columns, and what one of its rows stands
 * for.
 *
 * <p>The one type parameter of the reader family ({@link ResultConsumer}, {@link ResultProcessor},
 * {@link ListResult} ...) and of the engine that fills it. An implementation narrows both return
 * types to its own, and whoever holds the result then gets those without a cast:
 *
 * <pre>{@code
 * record Findings(List<Finding> columns, ResultGrain rowGrain) implements ResultInfo {}
 * }</pre>
 */
public interface ResultInfo {

    /** Nothing is known: no columns, and an unknown {@link RowGrain}. What bare SQL has. */
    ResultInfo NONE =
            new ResultInfo() {
                @Override
                public List<? extends ColumnInfo> columns() {
                    return List.of();
                }

                @Override
                public RowGrain rowGrain() {
                    return RowGrain.UNKNOWN;
                }

                @Override
                public String toString() {
                    return "ResultInfo.NONE";
                }
            };

    /** The output columns, in the order of the result; empty if they are not known, never null. */
    List<? extends ColumnInfo> columns();

    /**
     * What one row stands for; {@link RowGrain#UNKNOWN} where nothing was derived, never null.
     *
     * <p>A statement about the result and not about a column: the key of a row can be known
     * although the query does not return it.
     */
    RowGrain rowGrain();
}
