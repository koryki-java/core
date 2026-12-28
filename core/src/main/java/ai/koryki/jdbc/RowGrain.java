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

import java.util.Set;

/** What one row of a result stands for. */
public interface RowGrain {

    /** Nothing was derived. Every question is answered with {@code false}: nothing is promised. */
    RowGrain UNKNOWN =
            new RowGrain() {
                @Override
                public boolean known() {
                    return false;
                }

                @Override
                public boolean singleRow() {
                    return false;
                }

                @Override
                public boolean toldApartBy(Set<Integer> columns) {
                    return false;
                }

                @Override
                public String toString() {
                    return "RowGrain.UNKNOWN";
                }
            };

    /** Whether it is known what a row stands for. If not, the other answers are {@code false}. */
    boolean known();

    /** Whether the result has at most one row. */
    boolean singleRow();

    /**
     * Whether these columns tell all rows apart. {@code false} also means "not known".
     *
     * @param columns positions in {@link ResultInfo#columns()}, counted from 0
     */
    boolean toldApartBy(Set<Integer> columns);
}
