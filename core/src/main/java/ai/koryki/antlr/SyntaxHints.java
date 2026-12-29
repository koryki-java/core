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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.antlr.v4.runtime.Vocabulary;

/**
 * What ANTLR's own message cannot say: that a word is a keyword written in the wrong case, or one
 * typo away from one.
 */
public final class SyntaxHints {

    private static final Pattern KEYWORD = Pattern.compile("[A-Z][A-Z_]*");

    private static final Pattern WORD = Pattern.compile("^[A-Za-z_]{3,}");

    private static final int LETTERS_PER_EDIT = 3;

    private SyntaxHints() {}

    public record Hint(String keyword, Message message) {}

    public static List<String> keywords(Vocabulary vocabulary) {
        List<String> keywords = new ArrayList<>();
        for (int type = 0; type <= vocabulary.getMaxTokenType(); type++) {
            String name = literal(vocabulary, type);
            if (name != null && KEYWORD.matcher(name).matches()) {
                keywords.add(name);
            }
        }
        keywords.sort(Comparator.naturalOrder());
        return keywords;
    }

    public static String literal(Vocabulary vocabulary, int tokenType) {
        String name = vocabulary.getLiteralName(tokenType);
        if (name == null || name.length() < 2) {
            return null;
        }
        return name.substring(1, name.length() - 1);
    }

    public static Hint wrongCase(Vocabulary vocabulary, String text) {
        if (text == null) {
            return null;
        }
        String upper = text.toUpperCase(Locale.ROOT);
        if (!text.equals(upper) && keywords(vocabulary).contains(upper)) {
            return new Hint(upper, Message.of("syntax.upper-case", upper));
        }
        return null;
    }

    public static Hint unknownWord(Vocabulary vocabulary, String text) {
        if (text == null) {
            return null;
        }
        var m = WORD.matcher(text);
        if (!m.find()) {
            return null;
        }
        String word = m.group();
        Hint wrongCase = wrongCase(vocabulary, word);
        if (wrongCase != null) {
            return wrongCase;
        }
        String upper = word.toUpperCase(Locale.ROOT);
        int limit = Math.max(1, word.length() / LETTERS_PER_EDIT);
        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (String keyword : keywords(vocabulary)) {
            int d = distance(upper, keyword);
            if (d <= limit && d < bestDistance) {
                best = keyword;
                bestDistance = d;
            }
        }
        return best == null ? null : new Hint(best, Message.of("syntax.did-you-mean", best));
    }

    public static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int substitute = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), substitute);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}
