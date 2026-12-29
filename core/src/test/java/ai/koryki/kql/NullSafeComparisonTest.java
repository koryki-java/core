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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import java.io.IOException;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class NullSafeComparisonTest {

    private static LinkResolver resolver;

    @BeforeAll
    static void setUp() throws IOException {
        resolver = NorthwindService.resolver();
    }

    @Test
    void rendersAsAnsiDistinctness() {
        assertTrue(
                sql("FIND customers c, orders o FILTER c.region DISTINCT o.ship_region FETCH c.customer_id")
                        .contains("c.region IS DISTINCT FROM o.ship_region"));
    }

    @Test
    void negationFoldsToIsNotDistinctFrom() {
        String sql =
                sql(
                        "FIND customers c, orders o FILTER NOT c.region DISTINCT o.ship_region FETCH c.customer_id");
        assertTrue(sql.contains("c.region IS NOT DISTINCT FROM o.ship_region"), sql);
        assertFalse(sql.contains("NOT ("), sql);
    }

    /**
     * DISTINCT keeps its {@code FETCH DISTINCT} role. The word now appears in two grammar positions
     * — after FETCH, and between two expressions — which is only safe because they can never
     * overlap. This pins that: the row-deduplicating sense still parses and renders.
     */
    @Test
    void fetchDistinctStillDeduplicates() {
        assertTrue(
                sql("FIND orders o FETCH DISTINCT o.ship_city").contains("DISTINCT o.ship_city"));
    }

    @Test
    void bothSensesCoexistInOneQuery() {
        String sql =
                sql(
                        "FIND customers c, orders o FILTER c.region DISTINCT o.ship_region "
                                + "FETCH DISTINCT c.customer_id");
        assertTrue(sql.contains("DISTINCT c.customer_id"), sql);
        assertTrue(sql.contains("c.region IS DISTINCT FROM o.ship_region"), sql);
    }

    private static String sql(String kql) {
        return KQLTranspiler.builder(kql, resolver)
                .build()
                .getSql(new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")));
    }
}
