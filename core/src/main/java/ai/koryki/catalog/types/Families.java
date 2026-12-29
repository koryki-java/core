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
package ai.koryki.catalog.types;

import java.util.Set;

public final class Families {

    private Families() {}

    public static final TypeFamily NUMERIC =
            new FamilyGroup(
                    "NUMERIC",
                    Set.of(CoreTypeFamily.INTEGER, CoreTypeFamily.DECIMAL, CoreTypeFamily.FLOAT));

    public static final TypeFamily TEMPORAL =
            new FamilyGroup(
                    "TEMPORAL",
                    Set.of(CoreTypeFamily.DATE, CoreTypeFamily.TIME, CoreTypeFamily.TIMESTAMP));

    public static final TypeFamily NUMBER_OR_TEXT =
            new FamilyGroup(
                    "NUMBER_OR_TEXT",
                    Set.of(
                            CoreTypeFamily.INTEGER,
                            CoreTypeFamily.DECIMAL,
                            CoreTypeFamily.FLOAT,
                            CoreTypeFamily.TEXT));

    /**
     * What the numeric casts and {@code to_text} accept: a number, text, or a JSON value, which is
     * read as the scalar it holds (a JSON string without its quotes, a number as a number). A JSON
     * object or list has no scalar; what it gives is up to the dialect, see {@code
     * SqlDialect#jsonScalar}.
     */
    public static final TypeFamily CASTABLE =
            new FamilyGroup(
                    "CASTABLE",
                    Set.of(
                            CoreTypeFamily.INTEGER,
                            CoreTypeFamily.DECIMAL,
                            CoreTypeFamily.FLOAT,
                            CoreTypeFamily.TEXT,
                            CoreTypeFamily.JSON));

    /**
     * What a list can be made into rows from: a list, or JSON, whose array the catalog may declare.
     * Whether a JSON value is such an array is for the type to say ({@code shape}), not the family.
     */
    public static final TypeFamily LISTABLE =
            new FamilyGroup("LISTABLE", Set.of(CoreTypeFamily.ARRAY, CoreTypeFamily.JSON));

    public static final TypeFamily TEMPORAL_OR_TEXT =
            new FamilyGroup(
                    "TEMPORAL_OR_TEXT",
                    Set.of(
                            CoreTypeFamily.DATE,
                            CoreTypeFamily.TIME,
                            CoreTypeFamily.TIMESTAMP,
                            CoreTypeFamily.TEXT));

    public static final TypeFamily ADDITIVE =
            new FamilyGroup(
                    "ADDITIVE",
                    Set.of(
                            CoreTypeFamily.INTEGER,
                            CoreTypeFamily.DECIMAL,
                            CoreTypeFamily.FLOAT,
                            CoreTypeFamily.INTERVAL));

    /**
     * The operand domain of the arithmetic operators — numbers, temporal values and intervals.
     * {@link #ANY} minus TEXT, BOOLEAN, BLOB, JSON and UUID.
     */
    public static final TypeFamily ARITHMETIC =
            new FamilyGroup(
                    "ARITHMETIC",
                    Set.of(
                            CoreTypeFamily.INTEGER,
                            CoreTypeFamily.DECIMAL,
                            CoreTypeFamily.FLOAT,
                            CoreTypeFamily.DATE,
                            CoreTypeFamily.TIME,
                            CoreTypeFamily.TIMESTAMP,
                            CoreTypeFamily.INTERVAL));

    /**
     * Any value that can be put in order — the operand domain of the ordered comparisons ({@code
     * <}, {@code <=}, {@code >}, {@code >=}, {@code BETWEEN}). This is {@link #ANY} minus BLOB and
     * JSON, the two families with no portable order.
     */
    public static final TypeFamily ORDERED =
            new FamilyGroup(
                    "ORDERED",
                    Set.of(
                            CoreTypeFamily.BOOLEAN,
                            CoreTypeFamily.DATE,
                            CoreTypeFamily.DECIMAL,
                            CoreTypeFamily.FLOAT,
                            CoreTypeFamily.INTEGER,
                            CoreTypeFamily.TIME,
                            CoreTypeFamily.INTERVAL,
                            CoreTypeFamily.TIMESTAMP,
                            CoreTypeFamily.TEXT,
                            CoreTypeFamily.UUID));

    /**
     * Any value at all — the explicit, non-null wildcard for genuinely polymorphic operand
     * positions (comparison operands, {@code coalesce}/{@code case} results, the source of a cast).
     * Behaviourally equivalent to a {@code null} family in operand-family matching, but declared,
     * so every argument carries a type.
     */
    public static final TypeFamily ANY =
            new FamilyGroup(
                    "ANY",
                    Set.of(
                            CoreTypeFamily.BLOB,
                            CoreTypeFamily.BOOLEAN,
                            CoreTypeFamily.DATE,
                            CoreTypeFamily.DECIMAL,
                            CoreTypeFamily.FLOAT,
                            CoreTypeFamily.INTEGER,
                            CoreTypeFamily.TIME,
                            CoreTypeFamily.INTERVAL,
                            CoreTypeFamily.TIMESTAMP,
                            CoreTypeFamily.TEXT,
                            CoreTypeFamily.JSON,
                            CoreTypeFamily.UUID,
                            CoreTypeFamily.ARRAY,
                            CoreTypeFamily.STRUCT,
                            CoreTypeFamily.MAP));

    /**
     * The declared type of a lambda argument, {@code x -> x * 2}. A group without members: no
     * resolved value has this family, so a plain value where a lambda is declared fails the family
     * check, while the lambda itself, which resolves to no type of its own, passes as a wildcard
     * and is checked by {@code LambdaValidator}.
     */
    public static final TypeFamily LAMBDA = new FamilyGroup("LAMBDA", Set.of());

    public static final TypeFamily COMPLEX =
            new FamilyGroup(
                    "COMPLEX",
                    Set.of(CoreTypeFamily.ARRAY, CoreTypeFamily.STRUCT, CoreTypeFamily.MAP));
}
