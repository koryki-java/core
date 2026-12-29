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
package ai.koryki.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.Text;
import org.junit.jupiter.api.Test;

/**
 * The fourth surface, and the one that is easiest to overlook because it is not a value at all: the
 * query's own description.
 */
public class CommentInjectionTest {

    private static final String INJECTED = "SELECT 42 AS injected";

    @Test
    void aCarriageReturnInsideADescriptionCannotEndTheSqlComment() {
        String sql =
                Kql.sql("/* note\r" + INJECTED + " -- */ FIND customers c FETCH c.customer_id");

        assertPayloadStaysCommented(sql);
        assertTrue(sql.contains("--note"), sql);
    }

    @Test
    void everyLineOfAMultiLineDescriptionIsCommented() {
        String sql =
                Kql.sql("/* first line\n" + INJECTED + " */ FIND customers c FETCH c.customer_id");

        assertPayloadStaysCommented(sql);
    }

    @Test
    void aCrlfIsOneLineBreakAndIsCommented() {
        String sql = Kql.sql("/* note\r\n" + INJECTED + " */ FIND customers c FETCH c.customer_id");

        assertPayloadStaysCommented(sql);
        assertFalse(sql.contains("\r"), "a bare CR survived into the SQL:\n" + sql);
    }

    @Test
    void lineCommentMarksEveryKindOfLineBreak() {
        assertEquals("--a\n--b", Text.lineComment("--", "a\rb"));
        assertEquals("--a\n--b", Text.lineComment("--", "a\nb"));
        assertEquals("--a\n--b", Text.lineComment("--", "a\r\nb"));
        assertEquals("--a\n--b\n--c", Text.lineComment("--", "a\rb\nc"));
        assertEquals("--plain", Text.lineComment("--", "plain"));
        assertEquals("//a\n//b", Text.lineComment("//", "a\rb"));
    }

    /** The payload must appear, and every line it appears on must be a comment line. */
    private static void assertPayloadStaysCommented(String sql) {
        boolean seen = false;
        for (String line : sql.split("\\R", -1)) {
            if (!line.contains(INJECTED)) {
                continue;
            }
            seen = true;
            assertTrue(
                    line.startsWith("--"),
                    "the description broke out of its comment — this line is SQL: '"
                            + line
                            + "'\n\nfull SQL:\n"
                            + sql);
        }
        assertTrue(seen, "the payload is not in the rendered SQL at all:\n" + sql);
    }
}
