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
import static org.junit.jupiter.api.Assertions.assertThrows;

import ai.koryki.antlr.RangeException;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.LinkResolver;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A link that cannot be followed is reported where it is written, in words a writer can act on. */
public class LinkErrorTest {

    private static LinkResolver resolver;

    @BeforeAll
    public static void readNorthwindDB() throws IOException {
        resolver = NorthwindService.resolver();
    }

    /** Was a NullPointerException: {@code Cannot invoke "java.util.List.add(Object)"}. */
    @Test
    void aLinkFromAnEntityInPlaceOfAnAlias() {
        assertError(
                "FIND orders o, orders VIA customer_id customers c FETCH count(o) n",
                "unknown alias 'orders': no source with that alias is in scope here");
        assertError(
                "FIND orders o, x CROSS customers c FETCH count(o) n",
                "unknown alias 'x': no source with that alias is in scope here");
    }

    /** Was only the names of the two sources: {@code o orders a_totals t 1:20-1:40}. */
    @Test
    void twoBlocksThatNoLinkJoins() {
        assertError(
                "WITH a AS (FIND orders o FETCH o.ship_country country, count(o) n),"
                        + " b AS (FIND suppliers s FETCH count(s) mean)"
                        + " FIND a y, b z FILTER y.n > z.mean FETCH y.country country",
                "no link joins y and z: name one with VIA, or the columns both have in"
                        + " brackets, or write CROSS and the condition in FILTER");
    }

    /** Was one row for each day an order was placed, or for each customer, without an error. */
    @Test
    void aLinkNobodyWroteDoesNotRegroupABlock() {
        String block = "WITH a AS (FIND orders o FETCH max(o.order_date) last_day)";
        assertError(
                block + " FIND customers c, a l FETCH l.last_day last_day",
                "no link is written between c and l. The link same_customer would make the block a"
                        + " group by customer_id as well, which changes its result. To use the"
                        + " block as it is, write c CROSS a l and the condition in FILTER. If the"
                        + " link is meant, write it: c VIA same_customer a l");
        // the block may come first
        assertThrows(
                RangeException.class,
                () ->
                        violations(
                                block
                                        + " FIND a l, customers c"
                                        + " FETCH c.company_name name, l.last_day last_day"));
        assertThrows(
                RangeException.class,
                () ->
                        violations(
                                "WITH a AS (FIND orders o FETCH DISTINCT o.ship_country country)"
                                        + " FIND customers c, a l FETCH c.company_name name"));
    }

    @Test
    void aLinkThatIsWrittenOrChangesNothingStays() throws Exception {
        String block = "WITH a AS (FIND orders o FETCH max(o.order_date) last_day)";
        String fetch = " FETCH c.company_name name, l.last_day last_day";
        assertEquals(List.of(), violations(block + " FIND customers c, c a l" + fetch));
        assertEquals(
                List.of(),
                violations(block + " FIND customers c, c VIA same_customer a l" + fetch));
        assertEquals(List.of(), violations(block + " FIND customers c, c CROSS a l" + fetch));
        // the block returns the column of the link, or the rows it reads
        assertEquals(
                List.of(),
                violations(
                        "WITH a AS (FIND orders o"
                                + " FETCH o.customer_id cust, max(o.order_date) last_day)"
                                + " FIND customers c, a l"
                                + fetch));
        assertEquals(
                List.of(),
                violations(
                        "WITH a AS (FIND orders o FETCH o.order_date last_day)"
                                + " FIND customers c, a l"
                                + fetch));
    }

    private static List<?> violations(String kql) {
        return new KQLTranspiler(kql, resolver).violations();
    }

    private static void assertError(String kql, String message) {
        KQLTranspiler t = new KQLTranspiler(kql, resolver);
        RangeException e = assertThrows(RangeException.class, t::violations, kql);
        assertEquals(message, e.getMessage());
        assertEquals(kql.lastIndexOf(", ") + 3, e.getRange().getStart().getPos(), kql);
    }
}
