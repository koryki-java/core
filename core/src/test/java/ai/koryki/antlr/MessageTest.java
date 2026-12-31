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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.validate.Violation;
import ai.koryki.kql.Generator;
import ai.koryki.kql.Headers;
import ai.koryki.kql.QueryRewriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MessageTest {

    /** A new language is tested once it stands here. */
    private static final List<Locale> LANGUAGES =
            List.of(
                    Locale.GERMAN,
                    Locale.FRENCH,
                    Locale.forLanguageTag("es"),
                    Locale.ITALIAN,
                    Locale.forLanguageTag("pt"));

    @Test
    void everyMessageIsThereInEachLanguageWithTheSameValues() throws Exception {
        Properties english = read("messages.properties");
        assertFalse(english.isEmpty());
        for (Locale l : LANGUAGES) {
            Properties own = read("messages_" + l.getLanguage() + ".properties");
            assertEquals(english.keySet(), own.keySet(), l.getLanguage());
            for (String key : english.stringPropertyNames()) {
                assertEquals(
                        values(english.getProperty(key)),
                        values(own.getProperty(key)),
                        l + " " + key);
            }
        }
    }

    @Test
    void aMessageIsReadInTheLanguageAskedForAndInEnglishOtherwise() {
        Message m = Message.of("alias.bound", "{1}", Message.of("alias.list"), "t");
        assertEquals(
                "ambiguous alias '{1}': already bound to a list, cannot rebind it to t",
                m.toString());
        assertEquals(m.toString(), m.in(Locale.JAPANESE));
        assertEquals(
                "Der Kurzname „{1}“ gehört schon zu einer Liste und kann nicht auch für t stehen",
                m.in(Locale.GERMANY));
        assertEquals(
                "O alias “{1}” já designa uma lista e não pode designar também t",
                m.in(Locale.forLanguageTag("pt-BR")));
        assertEquals("{0} as it is", Message.plain("{0} as it is").in(Locale.GERMAN));
    }

    @Test
    void aViolationKeepsItsSuggestionsInEachLanguage() {
        Violation v =
                new Violation("schema", "x", null, Message.of("alias.unknown", "cc"))
                        .suggesting(List.of("a", "b", "c"));
        assertEquals("unknown alias cc — did you mean 'a', 'b' or 'c'?", v.getMessage());
        assertEquals(
                "Der Kurzname cc ist nicht bekannt – meinten Sie 'a', 'b' oder 'c'?",
                v.getMessage(Locale.GERMAN));
    }

    @Test
    void aSyntaxErrorIsReadInALanguageToo() throws Exception {
        assertEquals(
                "Das passt hier nicht: das Ende der Abfrage. Erwartet: ')' oder ','",
                syntaxError("FIND orders o FETCH sum(o.freight"));
        assertEquals(
                "Das passt hier nicht: 'find'. Erwartet: '(', FIND oder WITH; Schlüsselwörter werden"
                        + " großgeschrieben: FIND",
                syntaxError("find orders o FETCH o.freight"));
    }

    /** A value the grammar takes and Java does not is refused where it stands, in each language. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "FETCH o.freight LIMIT 99999999999|Die Zahl 99999999999 ist zu groß: höchstens 2147483647|37",
                "FETCH o.freight ASC 99999999999|Die Zahl 99999999999 ist zu groß: höchstens 2147483647|35",
                "FILTER o.order_date > \"2026-02-30\" FETCH o.freight|\"2026-02-30\" ist kein gültiges Datum und keine gültige Uhrzeit|37",
                "FILTER o.order_date > \"2026-01-01\" - 99999999999d FETCH o.freight|Die Zahl 99999999999d ist zu groß: höchstens 2147483647|52",
            })
    void aValueThatIsNoneIsRefusedWhereItStands(String rest, String expected, int position) {
        RangeException e =
                assertThrows(
                        RangeException.class, () -> generator().toSql("FIND orders o " + rest));
        assertEquals(expected, e.getText().in(Locale.GERMAN));
        assertEquals(position, e.getRange().getStart().getPos());
    }

    @Test
    void aRewrittenQueryKeepsTheLanguagesOfAnError() {
        LinkResolver resolver =
                NorthwindService.resolver()
                        .queryRewriter(kql -> new QueryRewriter.Rewrite(kql, r -> r));
        RangeException e =
                assertThrows(
                        RangeException.class,
                        () ->
                                generator(resolver)
                                        .toSql("FIND orders o FETCH o.freight LIMIT 99999999999"));
        assertEquals(
                "Le nombre 99999999999 est trop grand\u00a0: au maximum 2147483647",
                e.getText().in(Locale.FRENCH));
    }

    private static Generator<Headers> generator() {
        return generator(NorthwindService.resolver());
    }

    private static Generator<Headers> generator(LinkResolver resolver) {
        return new Generator<>(
                resolver,
                () -> new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")),
                Headers::of);
    }

    private static String syntaxError(String kql) throws Exception {
        ai.koryki.kql.KQLReader reader = new ai.koryki.kql.KQLReader(kql, false);
        reader.getQuery();
        return reader.getPanic().get(0).getText().in(Locale.GERMAN);
    }

    private static TreeSet<String> values(String text) {
        TreeSet<String> found = new TreeSet<>();
        Pattern.compile("\\{\\d}").matcher(text).results().forEach(m -> found.add(m.group()));
        return found;
    }

    private static Properties read(String name) throws Exception {
        Properties p = new Properties();
        try (InputStream in = Message.class.getResourceAsStream("/ai/koryki/" + name)) {
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p;
    }
}
