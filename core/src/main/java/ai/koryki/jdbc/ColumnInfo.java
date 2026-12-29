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

import ai.koryki.catalog.types.TypeDescriptor;
import ai.koryki.presentation.Presentation;
import ai.koryki.quantity.Quantity;

/** What the read layer knows about one output column. */
public interface ColumnInfo {

    default String toString(Object o) {
        return o != null ? o.toString() : "";
    }

    void setHeader(String header);

    default String getHeader() {
        return null;
    }

    /**
     * Resolved logical type of this output column (the type of the FETCH expression, including
     * computed ones). Enables type-driven decode and locale-aware presentation at the read
     * boundary. Default no-ops keep existing implementations valid; {@code null} = type unknown.
     */
    default void setTypeDescriptor(TypeDescriptor type) {}

    default TypeDescriptor getTypeDescriptor() {
        return null;
    }

    /**
     * How this column's values should read — decimal places, significant digits, and later
     * percentages or addresses. {@code null} = nothing concluded, render at full precision.
     *
     * <p>Separate from {@link #getTypeDescriptor()} because it is a different statement: the type
     * says what a value <em>is</em>, the presentation how it should be <em>shown</em>. Folding a
     * display scale into the type would make the type lie, and eight dialects' goldens read it.
     */
    default Presentation getPresentation() {
        return null;
    }

    /** The name the query gives this column in FETCH; {@code null} when it gives none. */
    default String getAlias() {
        return null;
    }

    /**
     * The figure the column is the value of; {@code null} = none is known, or the column is
     * calculated from several and is none of them.
     */
    default Metric getMetric() {
        return null;
    }

    /**
     * What the values measure, and in which unit; never {@code null}, but {@link Quantity#UNKNOWN}.
     */
    default Quantity getQuantity() {
        return Quantity.UNKNOWN;
    }

    /**
     * The step of time a value stands for; {@code null} = none, or none with a name. The type
     * cannot tell: the date 2024-01-01 and the number 202401 both stand for a month, and so does
     * the 1 of {@link #isCyclic()}.
     */
    default TimeGrain getGrain() {
        return null;
    }

    /**
     * Whether the values are a part of the calendar that comes again, such as the month of the year
     * or the day of the week. After the last one follows the first, and the same value stands for
     * many points in time. A year does not come again, nor does 202401. {@code false} also where
     * nothing was derived.
     */
    default boolean isCyclic() {
        return false;
    }

    default ColumnOrder getOrder() {
        return null;
    }

    /**
     * Whether the question split its result by this column, as "per country" does. {@code false}
     * also where nothing was derived.
     */
    default boolean isSplit() {
        return false;
    }
}
