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
package ai.koryki.trino.northwind;

import ai.koryki.databases.cases.Fixtures;
import ai.koryki.jdbc.ResultProcessor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The memory catalog of the Trino of {@code trino.northwind.url}: same host, same user, catalog
 * {@code memory}, schema {@code default}.
 *
 * <p>The complex-types beds ({@code check_complex} and its views, {@code check_shared}) live there
 * because the MariaDB connector the other Northwind tables are read through has no nested types.
 * The memory connector forgets every table when Trino restarts, so the first test of a run that
 * needs them recreates them from the northwind scripts under {@code test.root} (the {@code
 * northwind-fixtures} submodule, or the checkout {@code test.root} names) -- the same scripts
 * {@code ./gradlew :trino:createDatabase} in the northwind project runs. Only when a table or view
 * is missing: a complete catalog is left alone, so a run never drops what another run is reading.
 *
 * <p>This is the one place the suites write to a database. The memory catalog holds nothing but
 * these beds, and they are disposable by design.
 */
public final class TrinoMemory {

    /** Where the northwind project keeps the Trino scripts, below {@code test.root}. */
    static final String SCRIPTS = "trino/src/main/resources/ai/koryki/trino/databases/northwind/db";

    static final List<String> SCRIPT_FILES =
            List.of("data_check_complex.sql", "data_check_shared.sql");

    private static final Pattern CREATED =
            Pattern.compile(
                    "^\\s*CREATE\\s+(?:OR\\s+REPLACE\\s+)?(?:TABLE|VIEW)\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?"
                            + "([A-Za-z_][A-Za-z0-9_]*)",
                    Pattern.CASE_INSENSITIVE);

    private static boolean ready;

    private TrinoMemory() {}

    /** A database on the memory catalog, its beds in place. */
    public static <P extends ResultProcessor<?>> NorthwindTrino<P> database(String name)
            throws SQLException {
        ensureBeds();
        return new NorthwindTrino<>(name, connection());
    }

    /** A connection to the memory catalog, without touching the beds. */
    public static Connection connection() throws SQLException {
        return NorthwindTrino.connection(
                System.getProperty("trino.northwind.user"),
                System.getProperty("trino.northwind.password"),
                url());
    }

    static String url() {
        return System.getProperty("trino.northwind.url")
                .replaceFirst("(jdbc:trino://[^/]+).*", "$1/memory/default");
    }

    /**
     * Recreates the beds when one of their tables or views is missing; once per test JVM. A catalog
     * that has them all is not touched.
     */
    public static synchronized void ensureBeds() throws SQLException {
        if (ready) {
            return;
        }
        Path dir = Fixtures.root().resolve(SCRIPTS);
        List<List<String>> scripts = new ArrayList<>();
        Set<String> expected = new LinkedHashSet<>();
        for (String file : SCRIPT_FILES) {
            List<String> statements = statements(read(dir.resolve(file)));
            scripts.add(statements);
            expected.addAll(created(statements));
        }
        try (Connection connection = connection()) {
            Set<String> present = present(connection);
            if (!present.containsAll(expected)) {
                Set<String> missing = new LinkedHashSet<>(expected);
                missing.removeAll(present);
                System.out.println(
                        "Trino memory catalog: " + missing + " missing, recreating from " + dir);
                try (Statement stmt = connection.createStatement()) {
                    for (List<String> statements : scripts) {
                        for (String sql : statements) {
                            stmt.execute(sql);
                        }
                    }
                }
                Set<String> after = present(connection);
                if (!after.containsAll(expected)) {
                    expected.removeAll(after);
                    throw new IllegalStateException(
                            "Trino memory catalog: still missing "
                                    + expected
                                    + " after the scripts ran");
                }
            }
        }
        ready = true;
    }

    private static Set<String> present(Connection connection) throws SQLException {
        Set<String> names = new HashSet<>();
        try (Statement stmt = connection.createStatement();
                ResultSet rs =
                        stmt.executeQuery(
                                "SELECT table_name FROM memory.information_schema.tables"
                                        + " WHERE table_schema = 'default'")) {
            while (rs.next()) {
                names.add(rs.getString(1).toLowerCase(Locale.ROOT));
            }
        }
        return names;
    }

    private static String read(Path script) {
        try {
            return Files.readString(script, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "The Trino bed script "
                            + script
                            + " is missing: is test.root a northwind checkout?",
                    e);
        }
    }

    /** The tables and views a script creates, lower case. */
    static Set<String> created(List<String> statements) {
        Set<String> names = new LinkedHashSet<>();
        for (String sql : statements) {
            Matcher m = CREATED.matcher(sql);
            if (m.find()) {
                names.add(m.group(1).toLowerCase(Locale.ROOT));
            }
        }
        return names;
    }

    /**
     * The statements of a Trino script: split at {@code ;}, without {@code --} comments, with
     * {@code '...'} literals and {@code "..."} identifiers kept whole (a doubled quote is the
     * escape). That is all the northwind Trino scripts use.
     */
    static List<String> statements(String sql) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int i = 0;
        int len = sql.length();
        while (i < len) {
            char c = sql.charAt(i);
            if (c == '-' && i + 1 < len && sql.charAt(i + 1) == '-') {
                while (i < len && sql.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '\'' || c == '"') {
                current.append(c);
                i++;
                while (i < len) {
                    char q = sql.charAt(i);
                    current.append(q);
                    i++;
                    if (q == c) {
                        if (i < len && sql.charAt(i) == c) {
                            current.append(c);
                            i++;
                        } else {
                            break;
                        }
                    }
                }
            } else if (c == ';') {
                add(result, current);
                i++;
            } else {
                current.append(c);
                i++;
            }
        }
        add(result, current);
        return result;
    }

    private static void add(List<String> result, StringBuilder current) {
        String s = current.toString().trim();
        if (!s.isEmpty()) {
            result.add(s);
        }
        current.setLength(0);
    }
}
