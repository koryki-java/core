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
package ai.koryki.databases.northwind;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.validate.Violation;
import ai.koryki.kql.Generator;
import ai.koryki.kql.Headers;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PromptQueriesTest {

    private static Generator<Headers> generator(String language) {
        return new Generator<>(
                NorthwindService.resolver(Locale.forLanguageTag(language)),
                () -> new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")),
                Headers::of);
    }

    static List<Arguments> queriesInTheGuide() {
        List<Arguments> out = new ArrayList<>();
        for (String language : List.of("en", "de")) {
            for (String query : indentedQueries(guide(language))) {
                out.add(Arguments.of(language, withoutChartClause(query)));
            }
        }
        return out;
    }

    /** The query without its chart clause, because this module cannot parse one. */
    private static String withoutChartClause(String query) {
        int chart = query.indexOf("\nVISUALIZE");
        return chart < 0 ? query : query.substring(0, chart).strip();
    }

    private static String guide(String language) {
        String path = "/ai/koryki/prompts/northwind/" + language + "/prompt.md";
        try (InputStream in = PromptQueriesTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("no such resource: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("could not read " + path, e);
        }
    }

    /** The guide indents its queries by four spaces instead of fencing them. */
    private static List<String> indentedQueries(String md) {
        List<String> out = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        for (String line : (md + "\nEND").split("\n", -1)) {
            if (line.startsWith("    ") && !line.isBlank()) {
                block.append(line, 4, line.length()).append('\n');
            } else if (line.isBlank() && block.length() > 0) {
                block.append('\n');
            } else {
                String query = block.toString().strip();
                if (query.startsWith("FIND") || query.startsWith("WITH")) {
                    out.add(query);
                }
                block.setLength(0);
            }
        }
        return out;
    }

    @ParameterizedTest(name = "[{0}] {1}")
    @MethodSource("queriesInTheGuide")
    void everyQueryInTheGuideIsValid(String language, String query) {
        Generator<Headers> generator = generator(language);

        List<Violation> errors = generator.validateKQL(query);
        assertTrue(errors.isEmpty(), () -> query + "\n-- " + errors);

        assertDoesNotThrow(() -> generator.formatKQL(query), query);
    }

    /** There are examples at all -- an extractor that silently found none would pass forever. */
    @Test
    void theGuideContainsExamples() {
        assertFalse(queriesInTheGuide().isEmpty(), "no queries extracted from prompt.md");
        assertTrue(
                indentedQueries(guide("en")).size() >= 10,
                "suspiciously few English examples: " + indentedQueries(guide("en")).size());
    }
}
