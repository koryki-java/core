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

/**
 * How a query orders by a column, see {@link ColumnInfo#getOrder()}.
 *
 * @param place the place in the ORDER of the query, counted from 1 without gaps. Not the number
 *     written in {@code DESC 2} and not the place in FETCH
 * @param descending whether the highest value comes first
 */
public record ColumnOrder(int place, boolean descending) {

    public ColumnOrder {
        if (place < 1) {
            throw new IllegalArgumentException("a place is counted from 1: " + place);
        }
    }
}
