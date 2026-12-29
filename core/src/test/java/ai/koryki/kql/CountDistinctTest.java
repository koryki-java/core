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
package ai.koryki.kql;

import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlDialect;
import ai.koryki.iql.SqlQueryRenderer;
import java.io.IOException;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** {@code count_distinct(x)} — the function form of SQL's {@code COUNT(DISTINCT x)}. */
public class CountDistinctTest {

    private static LinkResolver resolver;

    @BeforeAll
    static void setUp() throws IOException {
        resolver = NorthwindService.resolver();
    }

    @Test
    void rendersAsCountDistinct() {
        assertTrue(
                sql(
                                DuckdbBaseDialect.INSTANCE,
                                "FIND customers c FETCH c.country, count_distinct(c.customer_id) n")
                        .contains("COUNT(DISTINCT c.customer_id)"));
    }

    @Test
    void drivesGroupByInference() {
        assertTrue(
                sql(
                                DuckdbBaseDialect.INSTANCE,
                                "FIND customers c FETCH c.country, count_distinct(c.customer_id) n")
                        .contains("GROUP BY"));
    }

    private static String sql(SqlDialect dialect, String kql) {
        return KQLTranspiler.builder(kql, resolver)
                .functions(dialect.getFunctionRenderer())
                .build()
                .getSql(new SqlQueryRenderer(dialect, ZoneId.of("UTC")));
    }
}
