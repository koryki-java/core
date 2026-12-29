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
package ai.koryki.postgresql.iql;

import static org.junit.jupiter.api.Assertions.assertThrows;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.KQLTranspiler;
import java.io.IOException;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class CountDistinctWindowTest {

    private static LinkResolver resolver;

    @BeforeAll
    public static void setUp() throws IOException {
        resolver = NorthwindService.resolver();
    }

    @Test
    public void windowedCountDistinctIsRejected() {
        assertThrows(
                RuntimeException.class,
                () ->
                        KQLTranspiler.builder(
                                        "FIND customers c FETCH c.customer_id, "
                                                + "count_distinct(c.customer_id) OVER (PARTITION c.country) n",
                                        resolver)
                                .functions(PostgreSqlDialect.INSTANCE.getFunctionRenderer())
                                .build()
                                .getSql(
                                        new SqlQueryRenderer(
                                                PostgreSqlDialect.INSTANCE, ZoneId.of("UTC"))),
                "PostgreSQL cannot window COUNT(DISTINCT ...) — it must not render silently");
    }
}
