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
package ai.koryki.antlr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.validate.Violation;
import ai.koryki.kql.KQLTranspiler;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class PositionTest {

    private static LinkResolver resolver;

    @BeforeAll
    public static void readNorthwindDB() throws IOException {
        resolver = NorthwindService.resolver();
    }

    private static Violation firstViolation(String kql) {
        List<Violation> v =
                KQLTranspiler.builder(kql, resolver)
                        .functions(DuckdbBaseDialect.INSTANCE.getFunctionRenderer())
                        .build()
                        .violations();
        assertTrue(
                !v.isEmpty(), "the fixture must produce a violation, or it tests nothing: " + kql);
        return v.get(0);
    }

    /**
     * Counted by hand against the query text: {@code nonsense(} begins at the seventh character of
     * line 1, so the column is 7 — not the 6 an ANTLR offset would give.
     */
    @Test
    void theColumnIsOneBased() {
        //            1234567890123456789012345
        String kql = "FIND customers c FETCH nonsense(1) x";
        Range r = firstViolation(kql).getRange();

        assertEquals(1, r.getStart().getLine(), "single-line query");
        assertEquals(24, r.getStart().getPos(), "column counts from 1, like an editor");
    }

    @Test
    void aLaterLineCountsItsColumnsFromOneAgain() {
        String kql =
                "FIND customers c\n"
                        //    1234567
                        + "FETCH nonsense(1) x";
        Range r = firstViolation(kql).getRange();

        assertEquals(2, r.getStart().getLine());
        assertEquals(7, r.getStart().getPos());
    }

    @Test
    void theStopIsExclusive() {
        String kql = "FIND customers c FETCH nonsense(1) x";
        Range r = firstViolation(kql).getRange();

        int length = "nonsense(1)".length();
        assertEquals(
                r.getStart().getPos() + length,
                r.getStop().getPos(),
                "stop is one past the last character");
    }

    /**
     * A raw ANTLR column must not reach a Position. Nothing in the codebase constructs one that way
     * today; the guard is here so that the next caller who tries finds out immediately rather than
     * shipping a column that is one too far left.
     */
    @Test
    void aZeroBasedColumnIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Position(1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Position(0, 1));
    }
}
