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

import java.io.Serializable;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A text for the author of a query, kept as what it says so that it can be read in several
 * languages: the key of a text in a resource bundle and the values the text names.
 *
 * @param bundle the resource bundle; null for a text that is there in one wording only, the key
 * @param key the key of the text
 * @param values what the text names, as {0}, {1} and so on; a message among them is put into the
 *     same language
 */
public record Message(String bundle, String key, List<Object> values) implements Serializable {

    private static final String CORE = "ai.koryki.messages";

    private static final ResourceBundle.Control CONTROL =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    /** A text of core. */
    public static Message of(String key, Object... values) {
        return new Message(CORE, key, texts(values));
    }

    /** The values as they are read later: messages stay, everything else is a text from here on. */
    public static List<Object> texts(Object... values) {
        return java.util.Arrays.stream(values)
                .map(v -> v instanceof Message ? v : (Object) String.valueOf(v))
                .toList();
    }

    /** A text that is not translated: the same in every language. */
    public static Message plain(String text) {
        return new Message(null, String.valueOf(text), List.of());
    }

    /** Several texts one after the other. */
    public static Message join(Object... parts) {
        String all =
                java.util.stream.IntStream.range(0, parts.length)
                        .mapToObj(i -> "{" + i + "}")
                        .collect(Collectors.joining());
        return new Message(null, all, texts(parts));
    }

    /** The parts as "a, b or c", in the language the whole is read in. */
    public static Message or(List<String> parts) {
        return parts.size() < 2
                ? plain(String.join("", parts))
                : of(
                        "or",
                        String.join(", ", parts.subList(0, parts.size() - 1)),
                        parts.get(parts.size() - 1));
    }

    /** The text in a language, in English where it has none. */
    public String in(Locale locale) {
        String text =
                bundle == null
                        ? key
                        : ResourceBundle.getBundle(bundle, locale, CONTROL).getString(key);
        Function<Object, String> read =
                v -> v instanceof Message m ? m.in(locale) : String.valueOf(v);
        // in one pass and not a MessageFormat: the texts are full of quotes, a value may have
        // braces
        StringBuilder b = new StringBuilder();
        int at = 0;
        while (at < text.length()) {
            int value =
                    text.charAt(at) == '{' && at + 2 < text.length() && text.charAt(at + 2) == '}'
                            ? text.charAt(at + 1) - '0'
                            : -1;
            if (value >= 0 && value < values.size()) {
                b.append(read.apply(values.get(value)));
                at += 3;
            } else {
                b.append(text.charAt(at++));
            }
        }
        return b.toString();
    }

    /** The text in English. */
    @Override
    public String toString() {
        return in(Locale.ROOT);
    }
}
