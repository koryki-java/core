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

/** Every complete query written into a hand-authored category intro must actually transpile. */
class IntroExamplesTest {

    private static final Path INTROS = Path.of("src/main/resources/ai/koryki/tools/docs/intro");

    record Example(String where, String kql) {
        @Override
        public String toString() {
            return where;
        }
    }

    static Stream<Example> examples() throws IOException {
        List<Example> examples = new ArrayList<>();
        if (!Files.isDirectory(INTROS)) {
            return Stream.of();
        }
        try (Stream<Path> files = Files.list(INTROS)) {
            for (Path p :
                    (Iterable<Path>)
                            files.filter(f -> f.toString().endsWith(".md")).sorted()::iterator) {
                examples.addAll(queries(p.getFileName().toString(), Files.readString(p)));
            }
        }
        return examples.stream();
    }

    private static List<Example> queries(String file, String markdown) {
        List<Example> found = new ArrayList<>();
        List<String> block = new ArrayList<>();
        int blockStart = 0;
        boolean fenced = false;
        String[] lines = markdown.split(Text.NL, -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("```")) {
                if (fenced) {
                    add(found, file, blockStart, block);
                }
                fenced = !fenced;
                blockStart = i + 2;
                continue;
            }
            boolean inBlock = fenced || line.startsWith("    ");
            if (inBlock) {
                if (block.isEmpty()) {
                    blockStart = i + 1;
                }
                block.add(fenced ? line : line.substring(4));
            } else if (!line.isBlank()) {
                add(found, file, blockStart, block);
            }
        }
        add(found, file, blockStart, block);
        return found;
    }

    private static void add(List<Example> found, String file, int line, List<String> block) {
        String kql = String.join("\n", block).strip();
        block.clear();
        if (kql.startsWith("FIND")) {
            found.add(new Example(file + ":" + line, kql));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void introExampleTranspiles(Example example) throws IOException {
        LinkResolver resolver = DocDialects.resolvers().get("northwind");
        KQLTranspiler.builder(example.kql(), resolver)
                .build()
                .getSql(new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")));
    }
}
