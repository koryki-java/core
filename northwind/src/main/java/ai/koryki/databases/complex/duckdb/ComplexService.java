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
package ai.koryki.databases.complex.duckdb;

import ai.koryki.databases.SampleService;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlRenderer;
import ai.koryki.jdbc.Database;
import ai.koryki.jdbc.ResultInfo;
import ai.koryki.jdbc.ResultProcessor;
import ai.koryki.kql.KQLTranspiler;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The test bed for complex types: the table {@code check_complex} of the Northwind DuckDB database,
 * one column per shape of ARRAY, STRUCT, MAP and JSON, and nestings of them. DuckDB only, because
 * the other dialects have no counterpart for most of it.
 *
 * <p>Like the other beds, it needs the catalog from {@code koryki-northwind-catalog} and the
 * database from {@code koryki-northwind-duckdb} on the class path. The renderers are suppliers: the
 * engine asks for one for every query, so it holds none and can be shared.
 */
public class ComplexService<D extends ResultInfo, P extends ResultProcessor<D>>
        extends SampleService<D, P> {

    public static final String DB = "/ai/koryki/duckdb/databases/complex";
    public static final String ROOT = "/ai/koryki/duckdb/databases/complex/model";

    /** With {@link Locale#ENGLISH}, not with the default locale of the system. */
    public ComplexService(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info) {
        this(database, renderers, Locale.ENGLISH, info);
    }

    public ComplexService(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            Locale locale,
            Function<KQLTranspiler, D> info) {
        super(database, renderers, resolver(locale), info);
    }

    public static LinkResolver resolver() {
        return resolver(Locale.ENGLISH);
    }

    public static LinkResolver resolver(Locale locale) {
        return resolver(DB, ROOT, locale);
    }
}
