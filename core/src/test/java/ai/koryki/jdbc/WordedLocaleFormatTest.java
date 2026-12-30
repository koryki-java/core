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
package ai.koryki.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ai.koryki.catalog.types.TypeDescriptor;
import ai.koryki.jdbc.WordedLocaleFormat.Width;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class WordedLocaleFormatTest {

    private static final TypeDescriptor IV = TypeDescriptor.INTERVAL;

    private static long clock(long h, long m, long s) {
        return ((h * 3600) + (m * 60) + s) * 1_000_000_000L;
    }

    private final WordedLocaleFormat wide = WordedLocaleFormat.wide(Locale.ENGLISH);
    private final WordedLocaleFormat compact = WordedLocaleFormat.compact(Locale.ENGLISH);
    private final WordedLocaleFormat narrow = new WordedLocaleFormat(Locale.ENGLISH, Width.NARROW);

    @Test
    void pureClockIsHHMMSS() {
        assertEquals("01:02:03", wide.format(Interval.ofNanos(clock(1, 2, 3)), IV));
        assertEquals(
                "25:00:00", wide.format(Interval.ofNanos(clock(25, 0, 0)), IV)); // no 24h rollup
    }

    @Test
    void widthVariants() {
        Interval iv = Interval.ofMonths(14);
        assertEquals("1 year 2 months", wide.format(iv, IV));
        assertEquals("1 yr 2 mos", compact.format(iv, IV));
        assertEquals("1y 2mo", narrow.format(iv, IV));
    }

    @Test
    void singularVsPlural() {
        assertEquals("1 year", wide.format(Interval.ofMonths(12), IV));
        assertEquals("1 month", wide.format(Interval.ofMonths(1), IV));
        assertEquals("1 day", wide.format(Interval.ofDays(1), IV));
        assertEquals("2 days", wide.format(Interval.ofDays(2), IV));
    }

    @Test
    void mixedIsWordsPlusClock() {
        assertEquals(
                "1 year 2 months 1 day 01:02:03",
                wide.format(Interval.of(14, 1, clock(1, 2, 3)), IV));
        assertEquals(
                "1 yr 2 mos 1 day 01:02:03",
                compact.format(Interval.of(14, 1, clock(1, 2, 3)), IV));
    }

    @Test
    void zeroAndNegative() {
        assertEquals("00:00:00", wide.format(Interval.ZERO, IV));
        assertEquals("-1 day 01:02:03", wide.format(Interval.of(0, -1, -clock(1, 2, 3)), IV));
    }

    @Test
    void maxUnitsCapsToMostSignificant() {
        Interval full = Interval.of(14, 1, clock(1, 2, 3));
        assertEquals(
                "1 year", new WordedLocaleFormat(Locale.ENGLISH, Width.WIDE, 1).format(full, IV));
        assertEquals(
                "1 year 2 months",
                new WordedLocaleFormat(Locale.ENGLISH, Width.WIDE, 2).format(full, IV));
        assertEquals(
                "1 year 2 months 1 day",
                new WordedLocaleFormat(Locale.ENGLISH, Width.WIDE, 3).format(full, IV));
        assertEquals(
                "1 year 2 months 1 day 01:02:03",
                new WordedLocaleFormat(Locale.ENGLISH, Width.WIDE, 0).format(full, IV));
    }

    @Test
    void baseFormatStaysCanonical() {
        Interval iv = Interval.of(14, 1, clock(1, 2, 3));
        assertEquals(iv.toKql(), new LocaleFormat(Locale.ENGLISH).format(iv, IV));
    }

    @Test
    void theWordsAreInTheLanguageAskedFor() {
        Interval one = Interval.of(13, 1, 0);
        Interval two = Interval.of(26, 2, 0);
        assertWords("de-DE", "1 Jahr 1 Monat 1 Tag", one);
        assertWords("de-DE", "2 Jahre 2 Monate 2 Tage", two);
        assertWords("fr-FR", "1 an 1 mois 1 jour", one);
        assertWords("fr-FR", "2 ans 2 mois 2 jours", two);
        assertWords("es-ES", "1 año 1 mes 1 día", one);
        assertWords("es-ES", "2 años 2 meses 2 días", two);
        assertWords("it-IT", "1 anno 1 mese 1 giorno", one);
        assertWords("it-IT", "2 anni 2 mesi 2 giorni", two);
        assertWords("pt-BR", "1 ano 1 mês 1 dia", one);
        assertWords("pt-BR", "2 anos 2 meses 2 dias", two);
    }

    @Test
    void theLanguageOfTheJvmDoesNotMatter() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertWords("en-US", "2 days", Interval.ofDays(2));
            assertWords("ja-JP", "2 days", Interval.ofDays(2));
        } finally {
            Locale.setDefault(original);
        }
    }

    /** Every width has every word: a missing one fails when it is read. */
    @Test
    void eachLanguageHasTheWordsOfEachWidth() {
        for (String tag : new String[] {"en", "de", "fr", "es", "it", "pt"}) {
            for (Width width : Width.values()) {
                WordedLocaleFormat f = new WordedLocaleFormat(Locale.forLanguageTag(tag), width);
                f.format(Interval.of(13, 1, 0), IV);
                f.format(Interval.of(26, 2, 0), IV);
            }
        }
    }

    private static void assertWords(String tag, String expected, Interval iv) {
        assertEquals(expected, WordedLocaleFormat.wide(Locale.forLanguageTag(tag)).format(iv, IV));
    }
}
