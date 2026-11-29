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
package ai.koryki.iql.functions.catalog;

import static ai.koryki.iql.functions.FunctionArg.arg;

import ai.koryki.catalog.types.Families;
import ai.koryki.iql.functions.FunctionArg;
import ai.koryki.iql.functions.FunctionCategory;
import ai.koryki.iql.functions.FunctionDefinition;
import ai.koryki.iql.functions.FunctionKind;
import ai.koryki.iql.functions.FunctionRegistry;
import ai.koryki.iql.functions.FunctionSignature;
import ai.koryki.iql.functions.ReturnTypeInference;
import ai.koryki.iql.functions.ReturnTypes;

/**
 * Window-only functions: they answer a question about a row's position within a group of rows —
 * "which rank does this order have by freight", "what was the previous month's total" — and are
 * meaningless without the {@code OVER (…)} clause that says which rows and in what order.
 *
 * <p>They are {@link FunctionKind#WINDOW}, not AGGREGATE: they produce a value per row rather than
 * collapsing rows, so they must never trigger GROUP BY inference. {@code FunctionValidator}
 * enforces that each call carries an OVER clause, and that the ordered ones carry an ORDER BY
 * inside it.
 *
 * <p>No dialect overrides. All seven were measured native on all eight supported engines —
 * unusually, these are among the most portable functions in the catalog, not the least. {@code
 * percent_rank} was the one addition checked this way: DuckDB, PostgreSQL, MariaDB, Oracle, SQL
 * Server, SQLite and Trino were queried directly (2026-09-27), Snowflake taken from its own
 * published reference — it is the one entry in this file the others were compared against.
 */
public final class WindowFunctions {

    private WindowFunctions() {}

    public static void register(FunctionRegistry r) {
        r.register(
                def("row_number", ReturnTypes.BIGINT)
                        .signature(FunctionSignature.of())
                        .doc(
                                "Position of the row within its window, counting from 1. Ties are numbered "
                                        + "arbitrarily — use `rank` if equal values should share a number."));
        r.register(
                def("rank", ReturnTypes.BIGINT)
                        .signature(FunctionSignature.of())
                        .doc(
                                "Position of the row by the window's ordering, where equal values share a rank "
                                        + "and the next rank skips ahead: 1, 2, 2, 4."));
        r.register(
                def("dense_rank", ReturnTypes.BIGINT)
                        .signature(FunctionSignature.of())
                        .doc("Like `rank`, but without gaps after a tie: 1, 2, 2, 3."));
        r.register(
                def("percent_rank", ReturnTypes.FLOAT)
                        .signature(FunctionSignature.of())
                        .doc(
                                "Where the row sits along the window, from 0 (the first row) to 1 (the last): "
                                        + "`(rank - 1) / (rows in the window - 1)`. A single-row window is 0, not "
                                        + "an undefined division. Unlike `rank`, ties still share the same value, "
                                        + "but the scale runs 0 to 1 rather than counting positions."));
        r.register(
                def("cume_dist", ReturnTypes.FLOAT)
                        .signature(FunctionSignature.of())
                        .doc(
                                "The share of rows of the window that come at or before this one in the "
                                        + "window's ordering, from just above 0 to 1. Ties share a value, the "
                                        + "one of the last of them: unlike `percent_rank`, the first row is not 0."));
        r.register(
                def("first_value", ReturnTypes.ARG0)
                        .args(arg("value", Families.ANY, "the value to read"))
                        .doc(
                                "The value of the first row of the partition in the window's ordering. "
                                        + "Every row of a partition gets the same value."));
        r.register(
                def("last_value", ReturnTypes.ARG0)
                        .args(arg("value", Families.ANY, "the value to read"))
                        .wholePartition()
                        .doc(
                                "The value of the last row of the partition in the window's ordering. "
                                        + "The call reads the whole partition, not the rows up to the current "
                                        + "one, so every row of a partition gets the same value."));
        r.register(
                def("nth_value", ReturnTypes.ARG0)
                        .args(
                                arg("value", Families.ANY, "the value to read"),
                                arg(
                                        "n",
                                        Families.NUMERIC,
                                        "which row of the frame, counting from 1"))
                        .wholePartition()
                        .doc(
                                "The value of the *n*-th row of the partition in the window's ordering, "
                                        + "counting from 1, blank when the partition has fewer rows. The call "
                                        + "reads the whole partition, so every row of it gets the same value."));
        r.register(
                def("ntile", ReturnTypes.BIGINT)
                        .args(
                                arg(
                                        "buckets",
                                        Families.NUMERIC,
                                        "how many groups to divide the rows into"))
                        .doc(
                                "Splits the window's rows into *buckets* groups of near-equal size and returns "
                                        + "which group the row falls in — quartiles with `ntile(4)`."));
        r.register(
                def("lag", ReturnTypes.ARG0)
                        .signature(
                                FunctionSignature.of(
                                        arg(
                                                "value",
                                                Families.ANY,
                                                "the value to read from an earlier row"),
                                        FunctionArg.optionalArg(
                                                "offset",
                                                Families.NUMERIC,
                                                "how many rows back to look; 1 (the previous row) by default"),
                                        FunctionArg.optionalArg(
                                                "default",
                                                Families.ANY,
                                                "value to use when there is no such row; null by default")))
                        .doc(
                                "The value from an earlier row of the window — the previous month's figure, "
                                        + "say, for comparing against this one."));
        r.register(
                def("lead", ReturnTypes.ARG0)
                        .signature(
                                FunctionSignature.of(
                                        arg(
                                                "value",
                                                Families.ANY,
                                                "the value to read from a later row"),
                                        FunctionArg.optionalArg(
                                                "offset",
                                                Families.NUMERIC,
                                                "how many rows forward to look; 1 (the next row) by default"),
                                        FunctionArg.optionalArg(
                                                "default",
                                                Families.ANY,
                                                "value to use when there is no such row; null by default")))
                        .doc("The value from a later row of the window — the mirror of `lag`."));
    }

    private static FunctionDefinition def(String name, ReturnTypeInference type) {
        return new FunctionDefinition(name, type, FunctionKind.WINDOW)
                .category(FunctionCategory.WINDOW);
    }
}
