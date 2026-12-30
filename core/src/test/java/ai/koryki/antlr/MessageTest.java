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

import ai.koryki.iql.validate.Violation;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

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
