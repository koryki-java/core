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
 */
public record ParserLimits(int maxDepth, int maxTokens, int maxChars) {

    public static final String MAX_DEPTH_PROPERTY = "ai.koryki.antlr.parserlimits.maxdepth";
    public static final String MAX_TOKENS_PROPERTY = "ai.koryki.antlr.parserlimits.maxtoken";
    public static final String MAX_CHARS_PROPERTY = "ai.koryki.antlr.parserlimits.maxchar";

    public static final int BUILTIN_MAX_DEPTH = 200;

    public static final int BUILTIN_MAX_TOKENS = 20_000;

    public static final int BUILTIN_MAX_CHARS = 100_000;

    public static final ParserLimits DEFAULT = defaultLimits();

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
    public static ParserLimits defaultLimits() {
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
