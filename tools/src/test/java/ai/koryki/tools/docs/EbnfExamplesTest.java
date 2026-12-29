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
package ai.koryki.tools.docs;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import ai.koryki.antlr.Text;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.KQLTranspiler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The worked examples in {@code docs/KQL_EBNF.md} must still say what the transpiler does. */
class EbnfExamplesTest {

    private static final Path DOC = Path.of("../docs/KQL_EBNF.md");

    private static final String ARROW = "→";

    record Example(String where, String kql, String expected) {
        @Override
        public String toString() {
            return where + ": " + kql.lines().findFirst().orElse("");
        }
    }

    static Stream<Example> examples() throws IOException {
        if (!Files.isRegularFile(DOC)) {
            // Run from outside the module the relative path does not resolve. Failing loudly beats
            // reporting zero examples as a pass -- an empty run looks exactly like a green one.
            throw new IllegalStateException(
                    "not found: "
                            + DOC.toAbsolutePath().normalize()
                            + " — run this from the tools module, as Gradle does");
        }
        List<Example> found = new ArrayList<>();
        String[] lines = Files.readString(DOC).split(Text.NL, -1);
        boolean inBlock = false;
        List<String> query = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("```")) {
                if (inBlock && !query.isEmpty()) {
                    fail("unterminated example at " + DOC.getFileName() + ":" + (start + 1));
                }
                inBlock = line.startsWith("```kql");
                continue;
            }
            if (!inBlock || line.isBlank()) {
                continue;
            }
            if (line.strip().startsWith(ARROW)) {
                if (query.isEmpty()) {
                    fail("expectation without a query at " + DOC.getFileName() + ":" + (i + 1));
                }
                found.add(
                        new Example(
                                DOC.getFileName() + ":" + (start + 1),
                                String.join(Text.NL, query),
                                line.strip().substring(ARROW.length()).strip()));
                query.clear();
                continue;
            }
            if (query.isEmpty()) {
                start = i;
            }
            query.add(line);
        }
        if (!query.isEmpty()) {
            fail("example without an expectation at " + DOC.getFileName() + ":" + (start + 1));
        }
        return found.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void theExampleStillSaysWhatTheTranspilerDoes(Example example) throws IOException {
        LinkResolver resolver = DocDialects.resolvers().get("northwind");
        String actual;
        String kind;
        try {
            actual =
                    KQLTranspiler.builder(example.kql(), resolver)
                            .functions(DuckdbBaseDialect.INSTANCE.getFunctionRenderer())
                            .build()
                            .getSql(
                                    new SqlQueryRenderer(
                                            DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")));
            kind = "rendered SQL";
        } catch (RuntimeException e) {
            actual = e.getMessage() == null ? e.toString() : e.getMessage();
            kind = e.getClass().getSimpleName();
        }
        assertTrue(
                flat(actual).contains(flat(example.expected())),
                example.where()
                        + Text.NL
                        + "  query:    "
                        + example.kql().replace(Text.NL, " ")
                        + Text.NL
                        + "  expected: "
                        + example.expected()
                        + Text.NL
                        + "  "
                        + kind
                        + ": "
                        + flat(actual));
    }

    private static String flat(String s) {
        return s.replaceAll("\\s+", " ").strip();
    }
}
