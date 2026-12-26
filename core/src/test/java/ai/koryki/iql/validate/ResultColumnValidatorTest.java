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
import static org.junit.jupiter.api.Assertions.assertFalse;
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

/** The FIND whose rows are the answer has a FETCH, or the query is refused at that FIND. */
class ResultColumnValidatorTest {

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
        assertEquals(ResultColumnValidator.CATEGORY, v.getCategory());
        return v;
    }

    @Test
    void aQueryWithoutFetchIsRefusedAndNamesTheAlias() {
        Violation v = refused("FIND customers c FILTER c.country = 'Germany'");
        assertTrue(v.getMessage().contains("add FETCH c.<column>"), v.getMessage());
        assertFalse(v.getMessage().contains("branch"), v.getMessage());
    }

    @Test
    void itIsReportedAtTheLastFindNotAtTheBlocks() {
        Violation v =
                refused(
                        "WITH b AS (FIND orders o FETCH o.customer_id customer, count(o) n)\n"
                                + "FIND b x, x CROSS b y FILTER x.customer = y.customer");
        assertEquals(2, v.getRange().getStart().getLine());
    }

    @Test
    void aUnionWithoutFetchIsReportedOnceForAllItsBranches() {
        Violation v =
                refused("FIND customers c UNIONALL FIND customers d UNIONALL FIND customers e");
        assertTrue(v.getMessage().contains("in every branch"), v.getMessage());
    }

    @Test
    void aBlockAndAnExistsNeedNone() {
        assertDoesNotThrow(() -> sql("WITH b AS (FIND orders o) FIND b x FETCH count(x) n"));
        assertDoesNotThrow(
                () -> sql("FIND customers c FILTER EXISTS (c orders o) FETCH count(c) n"));
    }
}
