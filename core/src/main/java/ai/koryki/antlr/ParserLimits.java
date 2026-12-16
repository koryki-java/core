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

/**
 * How much a reader parses before it refuses a query: the bounds that keep a hostile or runaway
 * input from exhausting the stack or the heap.
 *
 * <p>The parser and every tree walker after it recurse once per level of the parse tree, so a few
 * thousand nested parentheses -- ten kilobytes of input -- end in a {@link StackOverflowError}.
 * {@code maxDepth} stops that before the first deep call. {@code maxTokens} bounds the work and
 * memory of lexing and parsing; it counts every token, whitespace and comments included. {@code
 * maxChars} bounds the input itself: a longer one is not read past the limit and not lexed at all,
 * which also covers what the token count cannot, such as one huge string literal.
 *
 * <p>The built-in defaults are far above what a real query needs: the deepest of the fixture
 * queries is 25 levels, the longest 727 tokens and 2,459 characters. {@link #DEFAULT} takes them
 * from the system properties {@value #MAX_DEPTH_PROPERTY}, {@value #MAX_TOKENS_PROPERTY} and
 * {@value #MAX_CHARS_PROPERTY} where those are set, read once when this class is loaded.
 *
 * @param maxDepth the most nested grammar rules, counted as levels of the parse tree
 * @param maxTokens the most tokens the lexer produces, hidden ones included
 * @param maxChars the most characters of input
 */
public record ParserLimits(int maxDepth, int maxTokens, int maxChars) {

    public static final String MAX_DEPTH_PROPERTY = "ai.koryki.antlr.parserlimits.maxdepth";
    public static final String MAX_TOKENS_PROPERTY = "ai.koryki.antlr.parserlimits.maxtoken";
    public static final String MAX_CHARS_PROPERTY = "ai.koryki.antlr.parserlimits.maxchar";

    /** Used where {@value #MAX_DEPTH_PROPERTY} is not set. */
    public static final int BUILTIN_MAX_DEPTH = 200;

    /** Used where {@value #MAX_TOKENS_PROPERTY} is not set. */
    public static final int BUILTIN_MAX_TOKENS = 20_000;

    /** Used where {@value #MAX_CHARS_PROPERTY} is not set. */
    public static final int BUILTIN_MAX_CHARS = 100_000;

    /** The limits every reader starts with: the system properties, else the built-in values. */
    public static final ParserLimits DEFAULT = fromSystemProperties();

    public ParserLimits {
        positive("maxDepth", maxDepth);
        positive("maxTokens", maxTokens);
        positive("maxChars", maxChars);
    }

    /**
     * The limits the system properties set now, each one not set at its built-in value.
     *
     * @throws IllegalArgumentException if a property is set but is no positive integer: a limit
     *     mistyped in the configuration fails at startup instead of silently becoming another
     */
    public static ParserLimits fromSystemProperties() {
        return new ParserLimits(
                property(MAX_DEPTH_PROPERTY, BUILTIN_MAX_DEPTH),
                property(MAX_TOKENS_PROPERTY, BUILTIN_MAX_TOKENS),
                property(MAX_CHARS_PROPERTY, BUILTIN_MAX_CHARS));
    }

    private static int property(String name, int builtin) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            return builtin;
        }
        int limit;
        try {
            limit = Integer.parseInt(value.strip().replace("_", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "system property " + name + " is no integer: '" + value + "'", e);
        }
        if (limit < 1) {
            throw new IllegalArgumentException(
                    "system property " + name + " must be positive: " + limit);
        }
        return limit;
    }

    private static void positive(String name, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException(name + " must be positive: " + limit);
        }
    }
}
