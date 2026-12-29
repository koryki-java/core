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
package ai.koryki.databases.cases;

import ai.koryki.antlr.Text;
import ai.koryki.catalog.Util;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** The switch that decides whether a missing golden file is written or reported as a failure. */
public final class Fixtures {

    public static final String PROPERTY = "fixtures.write";

    public static final String ROOT_PROPERTY = "test.root";

    /**
     * The system property carrying the path from the project root down to the corpus. Mandatory,
     * for the same reason {@link #ROOT_PROPERTY} is.
     */
    public static final String CORPUS_PROPERTY = "test.corpus";

    private static volatile Path root;

    private static String base() {
        String value = System.getProperty(CORPUS_PROPERTY);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "The property "
                            + CORPUS_PROPERTY
                            + " is not set — it says where below "
                            + ROOT_PROPERTY
                            + " the fixture module keeps the corpus."
                            + Text.NL
                            + "It is passed by the test task; a run outside Gradle has to set it.");
        }
        return value;
    }

    /** The fixture project's root directory, from {@code -Dtest.root}. */
    public static Path root() {

        Path local = root;
        if (local != null) {
            return local;
        }

        Path resolved = resolve(System.getProperty(ROOT_PROPERTY));
        root = resolved;
        return resolved;
    }

    static Path resolve(String value) {

        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "The property "
                            + ROOT_PROPERTY
                            + " is not set — it says where the shared"
                            + " test fixtures live."
                            + Text.NL
                            + "Set it with: ./gradlew test -D"
                            + ROOT_PROPERTY
                            + "=/path/to/koryki-java/northwind"
                            + Text.NL
                            + "Permanently: put "
                            + ROOT_PROPERTY
                            + "=... into gradle.properties.");
        }

        Path candidate = Path.of(value);
        if (!Files.isDirectory(candidate.resolve(base()))) {
            throw new IllegalStateException(
                    ROOT_PROPERTY
                            + "="
                            + value
                            + " does not point at the fixture project:"
                            + Text.NL
                            + candidate.resolve(base())
                            + " is not a directory."
                            + Text.NL
                            + "Expected the root directory of koryki-java/northwind.");
        }

        return candidate;
    }

    public static Path corpus() {
        return root().resolve(base());
    }

    public static Path queries(String schema) {
        return root().resolve(base()).resolve("queries/kql").resolve(schema);
    }

    public static Path expectedSql(String dialect, String schema) {
        return expected(dialect, schema).resolve("sql");
    }

    /**
     * The expected result as CSV — <em>not</em> per dialect but shared: the same query must return
     * the same rows everywhere. That is the whole point of the suite.
     */
    public static Path expectedCsv(String schema) {
        return expected("kql", schema).resolve("csv");
    }

    /** The violation goldens: per dialect, because what a dialect rejects is its own property. */
    public static Path expectedViolations(String dialect, String schema) {
        return expected(dialect, schema).resolve("violations");
    }

    public static Path expected(String dialect, String schema) {
        return root().resolve(base()).resolve("expected").resolve(dialect).resolve(schema);
    }

    public static Path iql(String schema) {
        return root().resolve(base()).resolve("iql").resolve(schema);
    }

    private Fixtures() {}

    /**
     * Whether missing golden files may be written. Besides the system property, {@code
     * FIXTURES_WRITE} from the environment is accepted — handy for CI runs that pass no JVM
     * arguments through.
     */
    public static boolean writeEnabled() {
        return Boolean.getBoolean(PROPERTY)
                || "true".equalsIgnoreCase(System.getenv("FIXTURES_WRITE"));
    }

    public static void writeOrFail(Object content, File target) {
        if (!writeEnabled()) {
            throw new AssertionError(
                    "Golden missing: "
                            + target
                            + Text.NL
                            + "It is no longer written automatically, or the test would only confirm"
                            + " the current behaviour."
                            + Text.NL
                            + "Create it with: ./gradlew test -D"
                            + PROPERTY
                            + "=true");
        }
        Util.text(content, target);
    }
}
