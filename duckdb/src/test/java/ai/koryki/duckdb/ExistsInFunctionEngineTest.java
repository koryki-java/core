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

package ai.koryki.duckdb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.cases.ListWithSqlResult;
import ai.koryki.databases.cases.StableFormat;
import ai.koryki.databases.northwind.duckdb.NorthwindDuckdb;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.LinkResolver;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.HeaderInfo;
import ai.koryki.kql.KQLTranspiler;
import java.io.IOException;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * An EXISTS inside a function, as in {@code sum(case(EXISTS (c orders o), 1, 0))}, starts from the
 * sources of the query around it.
 *
 * <p>Compared by rows with the same EXISTS in FILTER.
 */
class ExistsInFunctionEngineTest {

    private static LinkResolver resolver;
    private static Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> engine;

    @BeforeAll
    static void engine() {
        ZoneId utc = ZoneId.of("UTC");
        resolver = NorthwindService.resolver();
        engine =
                EngineBuilder.headers(
                                NorthwindDuckdb.<ListWithSqlResult<HeaderInfo>>northwind(utc),
                                resolver,
                                () -> new SqlQueryRenderer(utc))
                        .valueFormat(new StableFormat(Locale.ROOT))
                        .build();
    }

    private static long count(String kql) throws IOException {
        List<List<Object>> rows = engine.executeKQL(kql, ListWithSqlResult::new).getRows();
        assertEquals(1, rows.size(), kql);
        return Long.parseLong(String.valueOf(rows.get(0).get(0)));
    }

    private static final String HAS = "EXISTS (c orders o FILTER o.ship_via = 1)";

    /** The number of customers with an order shipped by the first shipper: some, but not all. */
    private static long having() throws IOException {
        long having = count("FIND customers c FILTER " + HAS + " FETCH count(c)");
        assertTrue(having > 0 && having < all(), "the checks would pass on two equal numbers");
        return having;
    }

    private static long all() throws IOException {
        return count("FIND customers c FETCH count(c)");
    }

    /** The part of a share: refused with "unknown alias 'c'", although FIND names it. */
    @Test
    void addsUpTheRowsThatHaveOne() throws IOException {
        assertEquals(having(), count("FIND customers c FETCH sum(case(" + HAS + ", 1, 0))"));
        assertEquals(
                all() - having(), count("FIND customers c FETCH sum(case(NOT " + HAS + ", 1, 0))"));
    }

    /** Refused by four databases; MariaDB gave one group with every customer, without an error. */
    @Test
    void aFigureIsNotGroupedByIt() {
        String grouped = "FIND customers c FETCH case(" + HAS + ", 'yes', 'no') kind, count(c) n";
        assertRefused(grouped + " DESC");
        assertRefused("FIND customers c FETCH case(" + HAS + ", count(c), 0) n");
        assertRefused("WITH b AS (" + grouped + ") FIND b x FETCH x.kind");
    }

    private static void assertRefused(String kql) {
        String found = new KQLTranspiler(kql, resolver).violations().toString();
        assertTrue(found.contains("a figure cannot be grouped by EXISTS"), kql + ": " + found);
        assertTrue(found.contains("one row for each c"), found);
    }

    @Test
    void groupsInTheNextQuery() throws IOException {
        List<List<Object>> rows =
                engine.executeKQL(
                                "WITH b AS (FIND customers c FETCH c.customer_id id, case("
                                        + HAS
                                        + ", 'yes', 'no') kind) FIND b x"
                                        + " FETCH x.kind kind, count(x.id) n",
                                ListWithSqlResult::new)
                        .getRows();
        Map<String, Long> found = new TreeMap<>();
        rows.forEach(
                r -> found.put(String.valueOf(r.get(0)), Long.parseLong(String.valueOf(r.get(1)))));
        assertEquals(Map.of("yes", having(), "no", all() - having()), found);
    }

    /** Without a figure there is nothing to group: one row for each customer. */
    @Test
    void standsNextToTheColumnsOfItsRow() throws IOException {
        assertEquals(
                all(),
                engine.executeKQL(
                                "FIND customers c FETCH c.customer_id id, case("
                                        + HAS
                                        + ", 1, 0) n",
                                ListWithSqlResult::new)
                        .getRows()
                        .size());
    }

    @Test
    void marksTheRowsOfABlock() throws IOException {
        assertEquals(
                having(),
                count(
                        "WITH b AS (FIND customers c FETCH c.customer_id id, case("
                                + HAS
                                + ", 1, 0) n) FIND b x FETCH sum(x.n)"));
    }

    @Test
    void standsInAFunctionOfFilter() throws IOException {
        assertEquals(
                having(),
                count("FIND customers c FILTER case(" + HAS + ", 1, 0) = 1 FETCH count(c)"));
    }

    /** From a linked source, and with a condition that starts from its own source. */
    @Test
    void startsFromTheSourceItNames() throws IOException {
        assertEquals(
                count(
                        "FIND customers c, c orders o FILTER EXISTS (o order_details d FILTER"
                                + " d.quantity > 50) FETCH count(o)"),
                count(
                        "FIND customers c, c orders o FETCH sum(case(EXISTS (o order_details d"
                                + " FILTER case(EXISTS (d products p FILTER p.product_id > 0),"
                                + " d.quantity, 0) > 50), 1, 0))"));
    }

    /** The names of an EXISTS end with it, and those of one query are unknown to the next. */
    @Test
    void namesEndWithTheQuery() {
        assertUnknown(
                "o",
                "FIND customers c FETCH sum(case("
                        + HAS
                        + " AND EXISTS (o order_details d), 1, 0))");
        assertUnknown(
                "c",
                "WITH b AS (FIND customers c FETCH c.customer_id id) FIND orders o"
                        + " FETCH sum(case(EXISTS (c orders p), 1, 0))");
    }

    private static void assertUnknown(String alias, String kql) {
        RuntimeException e =
                assertThrows(
                        RuntimeException.class,
                        () -> new KQLTranspiler(kql, resolver).violations());
        assertTrue(e.getMessage().contains("unknown alias '" + alias + "'"), e.getMessage());
    }
}
