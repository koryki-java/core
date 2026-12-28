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

import java.util.Objects;

/**
 * The figure a column is the value of, such as the revenue of the orders.
 *
 * @param name what identifies it, in any language: {@code orders.revenue} for a measure {@code
 *     revenue} defined for the table {@code orders}, or the key of a figure recognized by its
 *     formula, such as {@code net-revenue}
 * @param label what a reader is shown, in the reader's language; never {@code null}, and the name
 *     where there is no better word
 * @param defined whether somebody defined the figure and the query reads it by its name; {@code
 *     false} when it was only recognized by the formula, which is a guess
 */
public record Metric(String name, String label, boolean defined) {

    public Metric {
        Objects.requireNonNull(name, "name");
        label = label == null || label.isBlank() ? name : label;
    }
}
