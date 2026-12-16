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

import java.io.IOException;
import java.io.Reader;
import java.util.List;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CharStreams;

/**
 * Refuses an input longer than {@code max} characters before it is lexed. A {@link Reader} is read
 * no further than one character past the limit, so a long input is never held in memory in full.
 * With {@code abort} the limit throws a {@link LimitExceededException}; without, it is a panic and
 * the input is replaced by an empty one, which the lexer ends at once.
 */
public final class CharLimit {

    private final int max;
    private final boolean abort;

    private Interval panic;

    public CharLimit(int max, boolean abort) {
        this.max = max;
        this.abort = abort;
    }

    /** Reads {@code in} up to the limit and closes it. */
    public CharStream read(Reader in) throws IOException {
        StringBuilder text = new StringBuilder();
        try (in) {
            char[] buffer = new char[8192];
            int n;
            // long: max may be Integer.MAX_VALUE, and one more must not overflow
            long room;
            while ((room = (long) max + 1 - text.length()) > 0
                    && (n = in.read(buffer, 0, (int) Math.min(buffer.length, room))) != -1) {
                text.append(buffer, 0, n);
            }
        }
        return text.length() > max ? exceeded(text) : CharStreams.fromString(text.toString());
    }

    /** The input itself, if it is within the limit. */
    public CharStream check(CharStream input) {
        if (input.size() <= max) {
            return input;
        }
        return exceeded(input.getText(org.antlr.v4.runtime.misc.Interval.of(0, max)));
    }

    private CharStream exceeded(CharSequence text) {
        // where the limit falls: the first character past it
        int line = 1;
        int col = 1;
        for (int i = 0; i < max; i++) {
            if (text.charAt(i) == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
        }
        Interval i =
                new Interval(
                        max,
                        max,
                        "the query is too long: more than " + max + " characters",
                        line,
                        col,
                        List.of(),
                        List.of());
        if (abort) {
            throw new LimitExceededException(i);
        }
        panic = i;
        return CharStreams.fromString("");
    }

    /** The limit as a panic, if it was crossed; empty otherwise. */
    public List<Interval> getPanic() {
        return panic == null ? List.of() : List.of(panic);
    }
}
