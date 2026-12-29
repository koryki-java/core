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
package ai.koryki.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlDialect;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.KQLTranspiler;
import ai.koryki.mariadb.iql.MariadbDialect;
import ai.koryki.mssql.iql.MssqlDialect;
import ai.koryki.oracle.iql.OracleDialect;
import ai.koryki.postgresql.iql.PostgreSqlDialect;
import ai.koryki.snowflake.iql.SnowflakeDialect;
import ai.koryki.sqlite.iql.SqliteDialect;
import ai.koryki.trino.iql.TrinoDialect;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Values SQL must not take as SQL, rendered for every dialect — the literal-side twin of {@link
 * HostileIdentifierTest}.
 */
class HostileLiteralTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    private enum Literal {
        STANDARD,
        BACKSLASH
    }

    private static final Map<String, Dialect> DIALECTS = dialects();

    private record Dialect(SqlDialect sql, Literal literal) {}

    private static Map<String, Dialect> dialects() {
        LinkedHashMap<String, Dialect> m = new LinkedHashMap<>();
        m.put("duckdb", new Dialect(DuckdbBaseDialect.INSTANCE, Literal.STANDARD));
        m.put("sqlite", new Dialect(SqliteDialect.INSTANCE, Literal.STANDARD));
        m.put("postgresql", new Dialect(PostgreSqlDialect.INSTANCE, Literal.STANDARD));
        m.put("trino", new Dialect(TrinoDialect.INSTANCE, Literal.STANDARD));
        m.put("oracle", new Dialect(OracleDialect.INSTANCE, Literal.STANDARD));
        m.put("mssql", new Dialect(MssqlDialect.INSTANCE, Literal.STANDARD));
        m.put("mariadb", new Dialect(MariadbDialect.INSTANCE, Literal.BACKSLASH));
        m.put("snowflake", new Dialect(SnowflakeDialect.INSTANCE, Literal.BACKSLASH));
        return Map.copyOf(m);
    }

    private static LinkResolver resolver;

    private static LinkResolver resolver() {
        if (resolver == null) {
            resolver = NorthwindService.resolver();
        }
        return resolver;
    }

    private static String sql(SqlDialect dialect, String kql) {
        return KQLTranspiler.builder(kql, resolver())
                .functions(dialect.getFunctionRenderer())
                .build()
                .getSql(new SqlQueryRenderer(dialect, UTC));
    }

    @Test
    void anEscapedQuoteIsOneLiteralOnEveryDialect() {
        eachDialect(
                (name, d) -> {
                    String sql =
                            sql(
                                    d.sql(),
                                    "FIND customers c FILTER c.company_name = 'O\\'Brien'"
                                            + " FETCH c.city");
                    assertContained(name, sql, d.literal(), "Brien");
                });
    }

    @Test
    void theTautologyStaysInsideTheLiteralOnEveryDialect() {
        eachDialect(
                (name, d) -> {
                    String sql =
                            sql(
                                    d.sql(),
                                    "FIND customers c FILTER c.company_name = 'x\\' OR 1=1 --'"
                                            + " FETCH c.city");
                    assertContained(name, sql, d.literal(), "OR 1=1", "--");
                });
    }

    @Test
    void aStatementTerminatorStaysInsideTheLiteralOnEveryDialect() {
        eachDialect(
                (name, d) -> {
                    String sql =
                            sql(
                                    d.sql(),
                                    "FIND customers c FILTER c.company_name = 'x\\'; DROP TABLE"
                                            + " orders; --' FETCH c.city");
                    assertContained(name, sql, d.literal(), "DROP", ";");
                });
    }

    @Test
    void aBackslashBeforeTheEscapedQuoteDoesNotReopenTheLiteral() {
        eachDialect(
                (name, d) -> {
                    String sql =
                            sql(
                                    d.sql(),
                                    "FIND customers c FILTER c.company_name = 'x\\\\' OR 1=1 -- '"
                                            + " FETCH c.city");
                    assertContained(name, sql, d.literal(), "OR 1=1", "--");
                });
    }

    /**
     * The mechanism behind the case above, asserted directly so that a dialect which stops doubling
     * fails here with a message naming what it stopped doing, rather than only through the payload
     * test.
     */
    @Test
    void theEnginesThatReadBackslashesDoubleThem() {
        // The KQL literal holds two backslashes (KQL's only escape is \', so a backslash before
        // anything else is itself). Counted rather than matched against an escaped Java string:
        // four levels of escaping in one assertion is how the expectation gets written wrong.
        eachDialect(
                (name, d) -> {
                    String sql =
                            sql(
                                    d.sql(),
                                    "FIND customers c FILTER c.company_name = 'C:\\\\temp' FETCH"
                                            + " c.city");
                    int expected = d.literal() == Literal.BACKSLASH ? 4 : 2;
                    assertEquals(
                            expected,
                            sql.chars().filter(ch -> ch == '\\').count(),
                            name
                                    + " should write "
                                    + expected
                                    + " backslashes for the two the value holds, but wrote:\n"
                                    + sql);
                });
    }

    @Test
    void inAndLikeOperandsAreEscapedOnEveryDialect() {
        eachDialect(
                (name, d) -> {
                    assertContained(
                            name,
                            sql(
                                    d.sql(),
                                    "FIND customers c FILTER c.company_name IN ('safe', 'x\\' OR"
                                            + " 1=1 --') FETCH c.city"),
                            d.literal(),
                            "OR 1=1");
                    assertContained(
                            name,
                            sql(
                                    d.sql(),
                                    "FIND customers c FILTER c.company_name LIKE '%\\' OR 1=1 --%'"
                                            + " FETCH c.city"),
                            d.literal(),
                            "OR 1=1");
                });
    }

    /**
     * {@code to_interval}'s unit is read back out of its rendered literal by the dialects that
     * cannot express the unit as a value. Whatever a dialect does with a unit it does not know, the
     * author's text must not end up as SQL — so each is allowed to refuse, and is held to
     * containment if it does not.
     *
     * <p>Stated as "refuse or contain" rather than "refuse", because the right answer genuinely
     * differs: DuckDB shape-checks the word, Oracle re-uses the quoted literal, and a dialect that
     * renders the unit through a template never unquotes it at all.
     */
    @Test
    void aHostileIntervalUnitIsRefusedOrContainedOnEveryDialect() {
        eachDialect(
                (name, d) ->
                        refusedOrContained(
                                name,
                                d,
                                "FIND orders o FETCH to_interval(1, 'DAY, (SELECT company_name FROM"
                                        + " customers LIMIT 1) AS leaked')",
                                "SELECT company_name",
                                "leaked"));
    }

    @Test
    void aHostileDateTruncUnitIsRefusedOrContainedOnEveryDialect() {
        eachDialect(
                (name, d) ->
                        refusedOrContained(
                                name,
                                d,
                                "FIND orders o FETCH date_trunc('day, (SELECT company_name FROM"
                                        + " customers LIMIT 1) AS leaked', o.order_date)",
                                "SELECT company_name",
                                "leaked"));
    }

    /** An honest unit still renders, so the checks above did not simply turn the functions off. */
    @Test
    void honestUnitsStillRenderOnEveryDialect() {
        eachDialect(
                (name, d) -> {
                    sql(d.sql(), "FIND orders o FETCH to_interval(30, 'DAY') due");
                    sql(d.sql(), "FIND orders o FETCH date_trunc('month', o.order_date) m");
                });
    }

    /**
     * The alphabet a payload is built from, plus the characters that decide where a token ends.
     * Ordinary letters are in it so that the interesting characters land in the middle of text as
     * well as alone.
     */
    private static final char[] NASTY =
            ("'\"`\\/*-;()[]{}|%_$#@!=<>,. \t\r\n\u0000\u0085\u2028\u2029abcXY01".toCharArray());

    private static final int ROUNDS = 400;

    /**
     * Override with {@code -Dfuzz.seed=...} to re-run a specific sequence; the default is fixed so
     * that a red build is the same red build for everyone looking at it.
     */
    private static long seed() {
        return Long.getLong("fuzz.seed", 20260921L);
    }

    /** Whatever parses must render contained — for text nobody chose. */
    @Test
    void anyLiteralThatParsesRendersContained() {
        // One dialect per distinct literal syntax: the readings are what differ, and transpiling
        // all eight would buy repetition rather than coverage.
        for (String name : List.of("duckdb", "mariadb", "snowflake")) {
            Dialect d = DIALECTS.get(name);
            java.util.Random random = new java.util.Random(seed());
            int parsed = 0;
            for (int i = 0; i < ROUNDS; i++) {
                String body = randomText(random, 12);
                String kql = "FIND customers c FILTER c.company_name = '" + body + "' FETCH c.city";
                String sql;
                try {
                    sql = sql(d.sql(), kql);
                } catch (RuntimeException notAQuery) {
                    continue; // never parsed, never rendered — nothing reached any statement
                }
                parsed++;
                // skeleton() fails on its own if a literal never closes, which is the shape an
                // escaped-wrongly value takes before it is anything else.
                String skeleton =
                        skeleton(
                                name + " [seed " + seed() + ", round " + i + "]", sql, d.literal());
                assertTrue(
                        skeleton.contains("c.company_name = ''"),
                        name
                                + ": the value stopped being one literal [seed "
                                + seed()
                                + ", round "
                                + i
                                + "]\n"
                                + skeleton
                                + "\n\nfull SQL:\n"
                                + sql);
            }
            assertTrue(
                    parsed > ROUNDS / 10,
                    name
                            + ": only "
                            + parsed
                            + " of "
                            + ROUNDS
                            + " generated literals parsed — the generator is testing nothing");
        }
    }

    /** A description may add comment lines to the rendered SQL and nothing else. */
    @Test
    void anyDescriptionThatParsesAddsOnlyCommentLines() {
        Dialect d = DIALECTS.get("duckdb");
        String plain = "FIND customers c FETCH c.city";
        List<String> bare = statementLines(sql(d.sql(), plain));

        java.util.Random random = new java.util.Random(seed());
        int parsed = 0;
        for (int i = 0; i < ROUNDS; i++) {
            String note = randomText(random, 12);
            String sql;
            try {
                sql = sql(d.sql(), "/*" + note + "*/ " + plain);
            } catch (RuntimeException notAQuery) {
                continue;
            }
            parsed++;
            assertEquals(
                    bare,
                    statementLines(sql),
                    "a description added a line that is not a comment [seed "
                            + seed()
                            + ", round "
                            + i
                            + "]\n"
                            + sql);
        }
        assertTrue(
                parsed > ROUNDS / 10,
                "only "
                        + parsed
                        + " of "
                        + ROUNDS
                        + " generated descriptions parsed — the generator is testing nothing");
    }

    private static List<String> statementLines(String sql) {
        return java.util.Arrays.stream(sql.split("\\R", -1))
                .filter(l -> !l.startsWith("--"))
                .toList();
    }

    private static String randomText(java.util.Random random, int maxLength) {
        int n = random.nextInt(maxLength + 1);
        StringBuilder b = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            b.append(NASTY[random.nextInt(NASTY.length)]);
        }
        return b.toString();
    }

    @Test
    void everyDialectIsCovered() {
        // A dialect added without a line here would be silently untested.
        assertEquals(8, DIALECTS.size());
    }

    private static void refusedOrContained(String name, Dialect d, String kql, String... payload) {
        String sql;
        try {
            sql = sql(d.sql(), kql);
        } catch (KorykiaiException | UnsupportedOperationException refused) {
            // Both spellings count, and the difference is not meaningful here: DuckDB's shape
            // check raises KorykiaiException while the date_trunc switches raise
            // UnsupportedOperationException. What matters to this test is that no SQL was built
            // from the text at all.
            return;
        }
        assertContained(name, sql, d.literal(), payload);
    }

    private static void assertContained(
            String name, String sql, Literal syntax, String... payload) {
        String skeleton = skeleton(name, sql, syntax);
        for (String p : payload) {
            if (skeleton.contains(p)) {
                fail(
                        name
                                + ": '"
                                + p
                                + "' left its literal — under this engine's reading it is part of"
                                + " the statement:\n"
                                + skeleton
                                + "\n\nfull SQL:\n"
                                + sql);
            }
        }
    }

    private static String skeleton(String name, String sql, Literal syntax) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            if (c != '\'' && c != '"' && c != '`' && c != '[') {
                out.append(c);
                i++;
                continue;
            }
            char close = c == '[' ? ']' : c;
            // Backslash escapes apply inside string literals only; no engine honours them inside a
            // quoted identifier.
            boolean backslash = c == '\'' && syntax == Literal.BACKSLASH;
            int end = closing(sql, i, close, backslash);
            if (end < 0) {
                fail(
                        name
                                + ": unterminated "
                                + (c == '\'' ? "string literal" : "quoted identifier")
                                + " from offset "
                                + i
                                + " — this SQL does not parse:\n"
                                + sql);
            }
            out.append(c).append(close);
            i = end + 1;
        }
        return out.toString();
    }

    private static int closing(String sql, int open, char delimiter, boolean backslash) {
        int i = open + 1;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            if (backslash && c == '\\' && i + 1 < sql.length()) {
                i += 2;
                continue;
            }
            if (c == delimiter) {
                if (i + 1 < sql.length() && sql.charAt(i + 1) == delimiter) {
                    i += 2;
                    continue;
                }
                return i;
            }
            i++;
        }
        return -1;
    }

    private static void eachDialect(java.util.function.BiConsumer<String, Dialect> check) {
        DIALECTS.forEach(check);
    }
}
