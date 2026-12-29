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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import ai.koryki.databases.complex.duckdb.ComplexService;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.databases.oraview.OraViewService;
import ai.koryki.databases.temporal.duckdb.TemporalService;
import ai.koryki.databases.typecheck.duckdb.TypecheckService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.SqlRenderer;
import ai.koryki.jdbc.Database;
import ai.koryki.jdbc.ListResult;
import ai.koryki.jdbc.ResultInfo;
import ai.koryki.kql.Headers;
import ai.koryki.kql.KQLTranspiler;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** The engine of every sample service asks for a renderer for every query, so it can be shared. */
class ServiceRendererTest {

    private static final Database<ListResult<ResultInfo>> NO_DATABASE = () -> {};

    private static List<SampleService<?, ?>> services(Supplier<SqlRenderer> renderers) {
        Function<KQLTranspiler, ResultInfo> info = Headers::of;
        return List.of(
                new NorthwindService<>(NO_DATABASE, renderers, info),
                new NorthwindService<>(NO_DATABASE, renderers, Locale.ENGLISH, info),
                new TemporalService<>(NO_DATABASE, renderers, info),
                new TemporalService<>(NO_DATABASE, renderers, Locale.ENGLISH, info),
                new TypecheckService<>(NO_DATABASE, renderers, info),
                new TypecheckService<>(NO_DATABASE, renderers, Locale.ENGLISH, info),
                new OraViewService<>(NO_DATABASE, renderers, info),
                new OraViewService<>(NO_DATABASE, renderers, Locale.ENGLISH, info),
                new ComplexService<>(NO_DATABASE, renderers, info),
                new ComplexService<>(NO_DATABASE, renderers, Locale.ENGLISH, info));
    }

    @Test
    void everyServiceMakesARendererForEveryQuery() {
        AtomicInteger made = new AtomicInteger();
        List<SampleService<?, ?>> services =
                services(
                        () -> {
                            made.incrementAndGet();
                            return new SqlQueryRenderer(
                                    DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC"));
                        });
        assertEquals(0, made.get(), "building a service asks for no renderer");

        for (SampleService<?, ?> service : services) {
            String name = service.getClass().getSimpleName();
            assertNotSame(
                    service.getEngine().getRenderer(), service.getEngine().getRenderer(), name);
        }
        assertEquals(2 * services.size(), made.get());
    }
}
