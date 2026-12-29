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
package ai.koryki.databases;

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlRenderer;
import ai.koryki.jdbc.Database;
import ai.koryki.jdbc.ResultInfo;
import ai.koryki.jdbc.ResultProcessor;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.KQLTranspiler;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * An engine over one of the sample catalogs. Each subclass names its catalog; everything else is
 * the same for all of them and is here.
 *
 * <p>The catalog comes from {@code koryki-northwind-catalog}, which has to be on the class path.
 */
public abstract class SampleService<D extends ResultInfo, P extends ResultProcessor<D>> {

    private final Engine<D, P> engine;

    /**
     * @param renderers makes the renderer for one query, see {@link EngineBuilder}; the service's
     *     engine asks for one every time, so it can be shared
     */
    protected SampleService(
            Database<P> database,
            Supplier<? extends SqlRenderer> renderers,
            LinkResolver resolver,
            Function<KQLTranspiler, D> info) {
        engine = new EngineBuilder<D, P>(database, resolver, renderers).info(info).build();
    }

    public Engine<D, P> getEngine() {
        return engine;
    }

    /**
     * @param db the folder of {@code db.json}
     * @param model the folder of {@code model.json}, or of its languages
     */
    protected static LinkResolver resolver(String db, String model, Locale locale) {
        return new LinkResolver(
                locale, CatalogLoader.db(db), CatalogLoader.model(model, locale), true);
    }
}
