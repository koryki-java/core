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

/** A name stands once in a FETCH; the branches of a set operation have one each. */
class HeaderValidatorTest {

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
        assertEquals(HeaderValidator.CATEGORY, v.getCategory());
        return v;
    }

    @Test
    void twiceInTheFinalFetchIsRefusedAtTheSecond() {
        Violation v = refused("FIND customers c\nFETCH c.city a,\n  c.country a");
        assertTrue(v.getMessage().contains("duplicate header 'a'"), v.getMessage());
        assertEquals(3, v.getRange().getStart().getLine());
    }

    @Test
    void twiceInABlockIsRefusedOnce() {
        refused("WITH b AS (FIND customers c FETCH c.city a, c.country a) FIND b x FETCH x.a");
    }

    /** The columns of one FETCH, also when they are of several sources and one is a figure. */
    @Test
    void acrossSourcesItIsRefused() {
        refused("FIND customers c, c orders o FETCH c.city n, count(o) n");
    }

    @Test
    void inABlockAColumnsOwnNameCounts() {
        refused("WITH b AS (FIND customers c FETCH c.city, c.country city) FIND b x FETCH x.city");
        refused("WITH b AS (FIND customers c FETCH c.city, c.city) FIND b x FETCH x.city");
    }

    @Test
    void inTheFinalFetchColumnsWithoutAHeaderPass() {
        assertDoesNotThrow(
                () -> sql("FIND customers c, c orders o FETCH c.customer_id, o.customer_id"));
        assertDoesNotThrow(() -> sql("FIND customers c FETCH c.city, c.country city"));
    }

    @Test
    void theSameNamesInEveryBranchPass() {
        assertDoesNotThrow(
                () ->
                        sql(
                                "WITH b AS (FIND customers c FETCH c.city a, c.country n"
                                        + " UNIONALL FIND suppliers s FETCH s.city a, s.country n)"
                                        + " FIND b x FETCH x.a a, x.n n"));
    }

    @Test
    void twiceInALaterBranchIsRefused() {
        refused(
                "WITH b AS (FIND customers c FETCH c.city a, c.country n"
                        + " UNIONALL FIND suppliers s FETCH s.city a, s.country a)"
                        + " FIND b x FETCH x.a");
    }

    @Test
    void theSameNameInsideAndOutsideABlockPasses() {
        assertDoesNotThrow(
                () ->
                        sql(
                                "WITH b AS (FIND customers c FETCH c.city a, count(c) n)"
                                        + " FIND b x FETCH x.a a, sum(x.n) n"));
    }
}
