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
import ai.koryki.kql.HeaderInfo;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every query in examples.md is valid for northwind, and every query marked {@code kql-invalid} is
 * not.
 *
 * <p>The file is read by the chat, which puts it at the end of its system prompt, and by MCP
 * clients through {@code kqlExamples}. A model copies what it finds there: a broken example teaches
 * a broken query, and a "wrong" example that is in fact valid teaches nothing.
 *
 * <p>English only: northwind's German catalog names its entities in German ({@code bestellungen}),
 * so these examples are not valid German queries, and the chat does not offer them in a German
 * prompt. A German examples.md would need its own names.
 *
 * <p>As in {@link PromptQueriesTest}, chart clauses are cut off: this module's grammar has no
 * VISUALIZE. {@code agg()} needs the measures that koryki-measure adds one layer out, so those
 * examples are only checked where that layer is (the trial and demosrv validate the whole file).
 */
class ExamplesQueriesTest {

    private static final Pattern BLOCK =
            Pattern.compile("```(kql|kql-invalid)\\n(.*?)```", Pattern.DOTALL);

    private static Generator<HeaderInfo> generator() {
        return new Generator<>(
                NorthwindService.resolver(Locale.ENGLISH),
                () -> new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")),
                HeaderInfo::new);
    }

    /** From the classpath, as in {@link PromptQueriesTest}: what ships is what is read. */
    private static String examples() {
        return read("examples.md");
    }

    private static String read(String file) {
        String path = "/ai/koryki/prompts/northwind/en/" + file;
        try (InputStream in = ExamplesQueriesTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("no such resource: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("could not read " + path, e);
        }
    }

    private static List<String> blocks(String kind) {
        List<String> out = new ArrayList<>();
        Matcher m = BLOCK.matcher(examples());
        while (m.find()) {
            if (m.group(1).equals(kind)) {
                out.add(m.group(2).strip());
            }
        }
        return out;
    }

    /** The samples of the chat in steps: a line "Question: ...", then the query. */
    private static Stream<String> samples() {
        return Stream.of(read("steps/samples.md").split("(?m)^Question:.*$"))
                .map(String::strip)
                .filter(q -> !q.isEmpty());
    }

    static List<String> validExamples() {
        return Stream.concat(blocks("kql").stream(), samples())
                .filter(q -> !q.contains("agg("))
                .map(ExamplesQueriesTest::withoutChartClause)
                .toList();
    }

    static List<String> invalidExamples() {
        return blocks("kql-invalid");
    }

    private static String withoutChartClause(String query) {
        int chart = query.indexOf("\nVISUALIZE");
        return chart < 0 ? query : query.substring(0, chart).strip();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validExamples")
    void everyExampleIsValid(String query) {
        Generator<HeaderInfo> generator = generator();
        List<Violation> errors = generator.validateKQL(query);
        assertTrue(errors.isEmpty(), () -> query + "\n-- " + errors);
        assertDoesNotThrow(() -> generator.formatKQL(query), query);
    }

    /** The SQL habits the file warns about really fail: otherwise the warning is wrong. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidExamples")
    void everyCounterExampleIsInvalid(String query) {
        boolean invalid;
        try {
            invalid = !generator().validateKQL(query).isEmpty();
        } catch (RuntimeException e) {
            invalid = true; // a query that does not even parse is invalid too
        }
        assertTrue(invalid, () -> "marked kql-invalid but valid:\n" + query);
    }

    /** An extractor that silently found nothing would pass forever. */
    @Test
    void theFileHasExamples() {
        assertTrue(
                validExamples().size() >= 20,
                "suspiciously few examples: " + validExamples().size());
        assertFalse(invalidExamples().isEmpty(), "no kql-invalid counter-examples");
    }

    /** The file is for the chat too, which has none of the MCP server's lookup tools. */
    @Test
    void noMcpToolIsNamed() {
        String md = examples();
        for (String tool :
                List.of(
                        "findEntities",
                        "describeEntity",
                        "kqlFunctions",
                        "executeKQL",
                        "visualizeKQL",
                        "chartInstructions",
                        "descriptionOfDatabase")) {
            assertFalse(md.contains(tool), "examples.md names the MCP tool " + tool);
        }
    }
}
