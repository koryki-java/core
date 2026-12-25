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
package ai.koryki.iql.validate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.KQLTranspiler;
import java.io.IOException;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A FIND used as a value returns exactly one column, or the query is refused at that FIND. */
class SubqueryColumnValidatorTest {

    private static final String LAST =
            "WITH last AS (FIND orders x FETCH max(x.order_date) latest)\n";

    private static LinkResolver resolver;

    @BeforeAll
    static void setUp() throws IOException {
        resolver = NorthwindService.resolver();
    }

    private static String sql(String kql) {
        return KQLTranspiler.builder(kql, resolver)
                .build()
                .getSql(new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")));
    }

    private static Violation refused(String kql) {
        ValidateException e = assertThrows(ValidateException.class, () -> sql(kql));
        assertEquals(1, e.getViolations().size(), e.getMessage());
        Violation v = e.getViolations().get(0);
        assertEquals(SubqueryColumnValidator.CATEGORY, v.getCategory());
        return v;
    }

    @Test
    void inWithoutFetchIsRefusedAndNamesTheAlias() {
        Violation v =
                refused(
                        LAST
                                + "FIND orders o FILTER o.order_date IN (FIND last l)"
                                + " FETCH count(o) n");
        assertTrue(v.getMessage().contains("add FETCH l.<column>"), v.getMessage());
        assertEquals(2, v.getRange().getStart().getLine());
    }

    @Test
    void equalsWithoutFetchIsRefused() {
        refused(LAST + "FIND orders o FILTER o.order_date = (FIND last l) FETCH count(o) n");
    }

    @Test
    void aValueInFetchWithoutFetchIsRefused() {
        refused("FIND orders o FETCH count(o) / (FIND customers c) n");
    }

    @Test
    void insideAnExistsItIsRefusedToo() {
        refused(
                LAST
                        + "FIND customers c FILTER EXISTS (c orders o"
                        + " FILTER o.order_date = (FIND last l)) FETCH count(c) n");
    }

    @Test
    void twoColumnsAreRefusedWithTheCount() {
        Violation v =
                refused(
                        "FIND orders o FILTER o.customer_id IN"
                                + " (FIND customers c FETCH c.customer_id, c.city)"
                                + " FETCH count(o) n");
        assertTrue(v.getMessage().contains("this one returns 2"), v.getMessage());
    }

    @Test
    void oneColumnAndExistsPass() {
        assertDoesNotThrow(
                () ->
                        sql(
                                LAST
                                        + "FIND orders o FILTER o.order_date ="
                                        + " (FIND last l FETCH l.latest) FETCH count(o) n"));
        assertDoesNotThrow(
                () -> sql("FIND customers c FILTER EXISTS (c orders o) FETCH count(c) n"));
    }

    /**
     * An inner link restricts rows as a FILTER does, so a FIND without FILTER can mean something.
     */
    @Test
    void aLinkWithoutFilterIsARestrictionAndPasses() {
        assertDoesNotThrow(
                () ->
                        sql(
                                "FIND customers c FILTER EXISTS (c orders o, o order_details d)"
                                        + " FETCH count(c) n"));
        assertDoesNotThrow(
                () ->
                        sql(
                                "FIND customers c FILTER c.customer_id IN"
                                        + " (FIND customers k, k orders o FETCH k.customer_id)"
                                        + " FETCH count(c) n"));
    }

    /** The link says which rows, not which of their columns is compared. */
    @Test
    void aLinkDoesNotSayWhichColumnIsMeant() {
        Violation v =
                refused(
                        "FIND customers c FILTER c.customer_id IN"
                                + " (FIND customers k, k orders o) FETCH count(c) n");
        assertTrue(v.getMessage().contains("add FETCH k.<column>"), v.getMessage());
    }
}
