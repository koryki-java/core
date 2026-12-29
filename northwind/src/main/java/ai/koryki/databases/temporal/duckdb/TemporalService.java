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
package ai.koryki.databases.temporal.duckdb;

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

/** The test bed for dates, times and durations: the table {@code check_temporal}. */
public class TemporalService<D extends ResultInfo, P extends ResultProcessor<D>>
        extends SampleService<D, P> {

    public static final String DB = "/ai/koryki/duckdb/databases/temporal";
    public static final String ROOT = "/ai/koryki/duckdb/databases/temporal/model";

    /** With {@link Locale#ENGLISH}, not with the default locale of the system. */
    public TemporalService(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info) {
        this(database, renderers, Locale.ENGLISH, info);
    }

    public TemporalService(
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
