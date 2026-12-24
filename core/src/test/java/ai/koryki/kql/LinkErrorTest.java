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

    private static void assertError(String kql, String message) {
        KQLTranspiler t = new KQLTranspiler(kql, resolver);
        RangeException e = assertThrows(RangeException.class, t::violations, kql);
        assertEquals(message, e.getMessage());
        assertEquals(kql.lastIndexOf(", ") + 3, e.getRange().getStart().getPos(), kql);
    }
}
