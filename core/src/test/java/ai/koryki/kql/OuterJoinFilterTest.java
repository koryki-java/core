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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.RangeException;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import java.io.IOException;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** {@code CheckOuterJoinFilterRule} — the guard that keeps an optional join optional. */
public class OuterJoinFilterTest {

    private static LinkResolver resolver;

    @BeforeAll
    static void readNorthwindDB() throws IOException {
        resolver = NorthwindService.resolver();
    }

    private static String sql(String kql) {
        return KQLTranspiler.builder(kql, resolver)
                .build()
                .getSql(new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")));
    }

    @Test
    void crossEntityPredicateOnAnOptionalJoinIsRejected() {
        String kql =
                "FIND customers c, c+orders o FILTER c.city = o.ship_city FETCH c.company_name";
        RangeException e = assertThrows(RangeException.class, () -> sql(kql));

        assertTrue(e.getMessage().contains("c.city = o.ship_city"), e.getMessage());
        assertTrue(e.getMessage().contains("orders o"), e.getMessage());
        assertTrue(e.getMessage().contains("make the join required"), e.getMessage());
        assertNotNull(e.getRange(), "the failure must carry a position");
        // Columns are 1-based (Position); indexOf is 0-based, hence the +1. The query is one line,
        // so the offset into it is the column.
        assertEquals(kql.indexOf("c.city") + 1, e.getRange().getStart().getPos());
    }

    @Test
    void thePositionIsTheOffendingConjunct() {
        String kql =
                "FIND customers c, c+orders o "
                        + "FILTER o.freight > 10 AND c.city = o.ship_city FETCH c.company_name";
        RangeException e = assertThrows(RangeException.class, () -> sql(kql));

        assertEquals(
                kql.indexOf("c.city = o.ship_city") + 1,
                e.getRange().getStart().getPos(),
                e.getMessage());
    }

    @Test
    void functionOperandsAreNamedInTheMessage() {
        RangeException e =
                assertThrows(
                        RangeException.class,
                        () ->
                                sql(
                                        "FIND customers c, c+orders o FILTER length(o.ship_city) > length(c.city) "
                                                + "FETCH c.company_name"));
        assertTrue(e.getMessage().contains("length(o.ship_city) > length(c.city)"), e.getMessage());
    }

    @Test
    void singleAliasPredicateIsPushedIntoTheJoin() {
        String sql =
                sql(
                        "FIND customers c, c+orders o FILTER o.freight > 10 "
                                + "FETCH c.company_name, count(o)");
        assertTrue(sql.contains("LEFT OUTER JOIN"), sql);
        assertTrue(sql.contains("o.freight > 10"), sql);
        assertTrue(!sql.contains("WHERE"), "the filter belongs in ON, not WHERE:\n" + sql);
    }

    @Test
    void predicateOnTheRequiredSideStaysInWhere() {
        String sql =
                sql(
                        "FIND customers c, c+orders o FILTER c.city = 'Berlin' "
                                + "FETCH c.company_name, count(o)");
        assertTrue(sql.contains("LEFT OUTER JOIN"), sql);
        assertTrue(sql.contains("WHERE"), sql);
    }

    /**
     * The same cross-entity predicate is perfectly fine on a required join — WHERE and ON agree
     * there.
     */
    @Test
    void crossEntityPredicateOnARequiredJoinIsAccepted() {
        String sql =
                sql(
                        "FIND customers c, c orders o FILTER c.city = o.ship_city "
                                + "FETCH c.company_name");
        assertTrue(sql.contains("INNER JOIN"), sql);
        assertTrue(sql.contains("c.city = o.ship_city"), sql);
    }
}
