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

import java.util.Locale;
import org.junit.jupiter.api.Test;

class IdentifierTest {

    @Test
    void aPlainLowercaseNameNeedsNothing() {
        assertFalse(Identifier.needsQuoting("order_date"));
        assertFalse(Identifier.needsQuoting("amount"));
        assertFalse(Identifier.needsQuoting("_private"));
        assertFalse(Identifier.needsQuoting("x1"));
    }

    @Test
    void anythingOutsideTheBarePatternNeedsQuoting() {
        assertTrue(Identifier.needsQuoting("Revenue 2026"), "space");
        assertTrue(Identifier.needsQuoting("order-date"), "hyphen");
        assertTrue(Identifier.needsQuoting("amount €"), "non-ascii");
        assertTrue(Identifier.needsQuoting("2026"), "leading digit");
        assertTrue(Identifier.needsQuoting(""), "empty");
        assertTrue(Identifier.needsQuoting(null), "null");
    }

    /**
     * Mixed case needs quoting because bare it would be folded, and the two engines fold opposite
     * ways: {@code Amount} reaches {@code AMOUNT} on Oracle and {@code amount} on PostgreSQL.
     */
    @Test
    void aNameThatIsNotAllLowerCaseNeedsQuoting() {
        assertTrue(Identifier.needsQuoting("Amount"));
        assertTrue(Identifier.needsQuoting("SID"));
        assertFalse(Identifier.needsQuoting("sid"));
    }

    /** Keywords are the dialect's business, not this method's. */
    @Test
    void keywordsAreNotJudgedBySyntax() {
        assertFalse(Identifier.needsQuoting("order"), "a keyword is still syntactically plain");
        assertTrue(SqlDialect.isStandardReserved("order"));
        assertTrue(SqlDialect.isStandardReserved("ORDER"), "asked case-insensitively");
        assertFalse(SqlDialect.isStandardReserved("amount"));
        assertFalse(SqlDialect.isStandardReserved("date"), "Oracle's, not the standard's");
    }

    /** A name that merely contains a quote keeps it. */
    @Test
    void strippingRedundantQuotesDoesNotTruncateAName() {
        assertEquals("He said \"hi\"", Identifier.bare(Identifier.quoted, "He said \"hi\""));
        assertEquals("trailing\"", Identifier.bare(Identifier.quoted, "trailing\""));
        assertEquals("\"leading", Identifier.bare(Identifier.quoted, "\"leading"));
        assertEquals("\"", Identifier.bare(Identifier.quoted, "\""), "one character is not a pair");
        assertEquals(
                "wrapped", Identifier.bare(Identifier.quoted, "\"wrapped\""), "a real pair goes");
    }

    /** Case folding does not depend on the JVM's default locale. */
    @Test
    void foldingIsIndependentOfTheDefaultLocale() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"));
            // Proof the locale took effect, so the assertions below are not vacuous: this is the
            // dotless i, and it is what the unqualified call inside Identifier used to produce.
            assertEquals("cıty", "CITY".toLowerCase());

            assertEquals("city", Identifier.normal(Identifier.lowercase, "CITY"));
            assertEquals("city", Identifier.bare(Identifier.lowercase, "CITY"));
            assertEquals("CITY", Identifier.normal(Identifier.normal, "city"));
            assertTrue(SqlDialect.isStandardReserved("IN"));
        } finally {
            Locale.setDefault(original);
        }
    }

    /** An all-digit name is quoted; an empty one is left empty. */
    @Test
    void anEmptyNameIsNotTurnedIntoAPairOfQuotes() {
        assertEquals("", Identifier.normal(Identifier.lowercase, ""));
        assertEquals("\"2026\"", Identifier.normal(Identifier.lowercase, "2026"));
    }
}
