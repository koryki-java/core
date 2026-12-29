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

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlRenderer;
import ai.koryki.jdbc.Database;
import ai.koryki.jdbc.ResultInfo;
import ai.koryki.jdbc.ResultProcessor;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.Headers;
import ai.koryki.kql.KQLTranspiler;
import java.util.function.Function;
import java.util.function.Supplier;

public class TemporalService<D extends ResultInfo, P extends ResultProcessor<D>> {

    public static final String DB = "/ai/koryki/duckdb/databases/temporal";
    public static final String ROOT = "/ai/koryki/duckdb/databases/temporal/model";

    private final Engine<D, P> engine;

    /**
     * @param renderers makes the renderer for one query, see {@link EngineBuilder}; the service's
     *     engine asks for one every time, so it can be shared
     */
    public static <D extends ResultInfo, P extends ResultProcessor<D>> TemporalService<D, P> build(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info) {
        return new TemporalService<>(database, renderers, info);
    }

    public static <P extends ResultProcessor<ResultInfo>> TemporalService<ResultInfo, P> build(
            Database<P> database, Supplier<? extends SqlRenderer> renderers) {

        return new TemporalService<>(database, renderers, Headers::of);
    }

    /**
     * @deprecated one renderer for the life of the service, and so an engine for one caller at a
     *     time. Pass a supplier: {@code () -> new SqlQueryRenderer(dialect, zone)}.
     */
    @Deprecated
    public static <D extends ResultInfo, P extends ResultProcessor<D>> TemporalService<D, P> build(
            Database<P> database, SqlRenderer renderer, Function<KQLTranspiler, D> info) {
        return new TemporalService<>(database, renderer, info);
    }

    /**
     * @deprecated see {@link #build(Database, SqlRenderer, Function)}
     */
    @Deprecated
    public static <P extends ResultProcessor<ResultInfo>> TemporalService<ResultInfo, P> build(
            Database<P> database, SqlRenderer renderer) {

        return new TemporalService<>(database, renderer, Headers::of);
    }

    /** Create Service with Locale.ENGLISH, not system default Locale! */
    public TemporalService(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info) {
        this(database, renderers, java.util.Locale.ENGLISH, info);
    }

    public TemporalService(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            java.util.Locale locale,
            Function<KQLTranspiler, D> info) {

        this(database, renderers, resolver(locale), info);
    }

    public TemporalService(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            LinkResolver resolver,
            Function<KQLTranspiler, D> info) {
        engine = new EngineBuilder<D, P>(database, resolver, renderers).info(info).build();
    }

    /**
     * Create Service with Locale.ENGLISH, not system default Locale!
     *
     * @deprecated see {@link #build(Database, SqlRenderer, Function)}
     */
    @Deprecated
    public TemporalService(
            Database<P> database, SqlRenderer renderer, Function<KQLTranspiler, D> info) {
        this(database, renderer, java.util.Locale.ENGLISH, info);
    }

    /**
     * @deprecated see {@link #build(Database, SqlRenderer, Function)}
     */
    @Deprecated
    public TemporalService(
            Database<P> database,
            SqlRenderer renderer,
            java.util.Locale locale,
            Function<KQLTranspiler, D> info) {

        this(database, renderer, resolver(locale), info);
    }

    /**
     * @deprecated see {@link #build(Database, SqlRenderer, Function)}
     */
    @Deprecated
    public TemporalService(
            Database<P> database,
            SqlRenderer renderer,
            LinkResolver resolver,
            Function<KQLTranspiler, D> info) {
        engine = new EngineBuilder<D, P>(database, resolver, renderer).info(info).build();
    }

    public static LinkResolver resolver() {
        return resolver(java.util.Locale.ENGLISH);
    }

    public static LinkResolver resolver(java.util.Locale locale) {

        Schema db = CatalogLoader.db(DB);
        Model schema = CatalogLoader.model(ROOT, locale);
        LinkResolver resolver = new LinkResolver(locale, db, schema, true);
        return resolver;
    }

    public Engine<D, P> getEngine() {
        return engine;
    }
}
