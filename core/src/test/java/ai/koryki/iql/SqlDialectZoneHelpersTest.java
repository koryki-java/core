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
package ai.koryki.iql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/**
 * The two helpers every dialect's zone code leans on: {@code AT TIME ZONE} is a postfix operator
 * that binds tighter than {@code +}, so a value that is an expression must be wrapped before the
 * zone is applied to it, and a value that is one operand must not be wrapped for no reason.
 */
class SqlDialectZoneHelpersTest {

    @Test
    void anOperandIsLeftAlone() {
        for (String operand :
                new String[] {
                    "c.ts",
                    "\"c\".\"ts\"",
                    "`c`.`ts`",
                    "now()",
                    "CAST(c.ts AS DATE)",
                    "(c.ts + INTERVAL '1 hour')",
                    "date_trunc('day', c.ts)",
                    "'2024-01-01 00:00:00'"
                }) {
            assertEquals(operand, SqlDialect.atomic(operand), operand);
        }
    }

    @Test
    void anOperatorExpressionIsWrapped() {
        assertEquals("(c.ts + INTERVAL '10 hour')", SqlDialect.atomic("c.ts + INTERVAL '10 hour'"));
        assertEquals("(a - b)", SqlDialect.atomic("a - b"));
        assertEquals("(f(x) + g(y))", SqlDialect.atomic("f(x) + g(y)"));
    }

    @Test
    void aSpaceInsideQuotesOrParenthesesIsNotAnOperator() {
        assertEquals("'a b'", SqlDialect.atomic("'a b'"));
        assertEquals("\"a b\".c", SqlDialect.atomic("\"a b\".c"));
        assertEquals("f(a, b)", SqlDialect.atomic("f(a, b)"));
    }

    @Test
    void utcIsRecognisedWhateverItIsCalled() {
        assertTrue(SqlDialect.isUtc(ZoneId.of("UTC")));
        assertTrue(SqlDialect.isUtc(ZoneOffset.UTC));
        assertTrue(SqlDialect.isUtc(ZoneId.of("Z")));
        assertTrue(SqlDialect.isUtc(ZoneId.of("+00:00")));
        assertFalse(SqlDialect.isUtc(ZoneId.of("Europe/London")));
        assertFalse(SqlDialect.isUtc(ZoneId.of("America/New_York")));
        assertFalse(SqlDialect.isUtc(ZoneId.of("+01:00")));
    }
}
