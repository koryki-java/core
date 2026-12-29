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

import ai.koryki.antlr.Message;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** What the author probably meant, for a name the catalog does not have. */
public final class Suggest {

    private static final int MAX = 3;

    private Suggest() {}

    /**
     * Case and separators removed, so the comparison sees the name and not its spelling convention.
     */
    public static String normalize(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** Damerau-Levenshtein, in its optimal-string-alignment form: three rows wide. */
    public static int distance(String a, String b) {
        int[] beforePrevious = new int[b.length() + 1];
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
                if (i > 1
                        && j > 1
                        && a.charAt(i - 1) == b.charAt(j - 2)
                        && a.charAt(i - 2) == b.charAt(j - 1)) {
                    current[j] = Math.min(current[j], beforePrevious[j - 2] + 1);
                }
            }
            int[] swap = beforePrevious;
            beforePrevious = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

    /** How far a name of this length may stray and still count as a typo. */
    private static int limit(int length) {
        if (length <= 4) {
            return 1;
        }
        return length <= 8 ? 2 : 3;
    }

    /** The closest of {@code candidates} to {@code wrong}, nearest first, at most three. */
    public static List<String> closest(String wrong, Collection<String> candidates) {
        if (wrong == null || wrong.isBlank() || candidates == null) {
            return List.of();
        }
        String w = normalize(wrong);
        if (w.isEmpty()) {
            return List.of();
        }
        int limit = limit(w.length());
        record Scored(String name, int distance) {}
        List<Scored> scored = new ArrayList<>();
        for (String c : candidates) {
            if (c == null) {
                continue;
            }
            int d = distance(w, normalize(c));
            if (d <= limit) {
                scored.add(new Scored(c, d));
            }
        }
        scored.sort(Comparator.comparingInt(Scored::distance).thenComparing(Scored::name));
        return scored.stream().map(Scored::name).distinct().limit(MAX).toList();
    }

    public static String hint(List<String> names) {
        return text(names).toString();
    }

    public static Message text(List<String> names) {
        if (names == null || names.isEmpty()) {
            return Message.plain("");
        }
        return Message.of(
                "did-you-mean", Message.or(names.stream().map(n -> "'" + n + "'").toList()));
    }
}
