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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * An EXISTS starts from the source it names, whichever place that has in FIND.
 *
 * <p>Compared by rows: joined to the leading source instead, a query either fails, or runs and
 * answers another question. Each count is therefore written a second time without that EXISTS.
 */
class ExistsStartEngineTest {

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

    /** The link exists only from the second source: this one was refused. */
    @Test
    void startsFromTheSecondSource() throws IOException {
        long joined =
                count(
                        "FIND order_details d, d products p, p suppliers s"
                                + " FILTER s.country = 'Germany' FETCH count(d)");
        long has =
                count(
                        "FIND order_details d, d products p"
                                + " FILTER EXISTS (p suppliers s FILTER s.country = 'Germany')"
                                + " FETCH count(d)");
        long hasNot =
                count(
                        "FIND order_details d, d products p"
                                + " FILTER NOT EXISTS (p suppliers s FILTER s.country = 'Germany')"
                                + " FETCH count(d)");
        assertTrue(joined > 0);
        assertEquals(joined, has);
        assertEquals(count("FIND order_details d FETCH count(d)"), has + hasNot);
    }

    /** The link exists from both sources: this one ran and answered for the first of them. */
    @Test
    void startsFromTheSecondSourceWhereTheFirstHasTheLinkToo() throws IOException {
        long joined =
                count(
                        "FIND employees e, e VIA reports_to employees m,"
                                + " m VIA reports_to employees b FETCH count(e)");
        long has =
                count(
                        "FIND employees e, e VIA reports_to employees m"
                                + " FILTER EXISTS (m VIA reports_to employees b) FETCH count(e)");
        long all = count("FIND employees e, e VIA reports_to employees m FETCH count(e)");
        assertTrue(joined < all, "the check would pass on two equal numbers");
        assertEquals(joined, has);
    }

    /** The same with the columns written out instead of a link. */
    @Test
    void startsFromTheSecondSourceWithWrittenColumns() throws IOException {
        assertEquals(
                count(
                        "FIND employees e, e VIA reports_to employees m"
                                + " FILTER EXISTS (m VIA reports_to employees b) FETCH count(e)"),
                count(
                        "FIND employees e, e VIA reports_to employees m"
                                + " FILTER EXISTS (m employees b [reports_to = employee_id])"
                                + " FETCH count(e)"));
    }

    /** An EXISTS inside an EXISTS may start from a source outside both. */
    @Test
    void anInnerExistsStartsFromAnOuterSource() throws IOException {
        long apart =
                count(
                        "FIND customers c FILTER EXISTS (c orders o FILTER o.ship_via = 1)"
                                + " AND EXISTS (c orders p FILTER p.ship_via = 2) FETCH count(c)");
        long nested =
                count(
                        "FIND customers c FILTER EXISTS (c orders o FILTER o.ship_via = 1"
                                + " AND EXISTS (c orders p FILTER p.ship_via = 2)) FETCH count(c)");
        assertTrue(apart > 0 && apart < count("FIND customers c FETCH count(c)"));
        assertEquals(apart, nested);
    }

    /** One that starts from its neighbour, with a condition of its own. */
    @Test
    void anInnerExistsHasConditionsOfItsOwn() throws IOException {
        assertEquals(
                count(
                        "FIND customers c FILTER EXISTS (c orders o, o order_details d"
                                + " FILTER o.ship_via = 1 AND d.quantity > 50) FETCH count(c)"),
                count(
                        "FIND customers c FILTER EXISTS (c orders o FILTER o.ship_via = 1"
                                + " AND EXISTS (o order_details d FILTER d.quantity > 50))"
                                + " FETCH count(c)"));
    }

    /** The filter of an EXISTS was not looked at, so the database was the first to complain. */
    @Test
    void anUnknownColumnInsideAnInnerExistsIsReported() {
        String found =
                new KQLTranspiler(
                                "FIND customers c FILTER EXISTS (c orders o FILTER EXISTS"
                                        + " (o order_details d FILTER d.nothing > 50))"
                                        + " FETCH count(c)",
                                resolver)
                        .violations()
                        .toString();
        assertTrue(found.contains("nothing"), found);
    }

    @Test
    void anUnknownStartIsNamed() {
        String message;
        try {
            var violations =
                    new KQLTranspiler(
                                    "FIND customers c FILTER EXISTS (k orders o) FETCH count(c)",
                                    resolver)
                            .violations();
            message = violations.toString();
        } catch (RuntimeException e) {
            message = String.valueOf(e.getMessage());
        }
        assertTrue(message.contains("unknown alias 'k'"), message);
    }

    /** Inside the EXISTS the name would mean the inner source, and it would be joined to itself. */
    @Test
    void aStartHiddenByTheSourceItLeadsToIsRefused() {
        String message;
        try {
            var violations =
                    new KQLTranspiler(
                                    "FIND customers c, c orders o"
                                            + " FILTER EXISTS (o order_details o) FETCH count(c)",
                                    resolver)
                            .violations();
            message = violations.toString();
        } catch (RuntimeException e) {
            message = String.valueOf(e.getMessage());
        }
        assertTrue(message.contains("another alias"), message);
    }
}
