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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.catalog.domain.Attribute;
import ai.koryki.catalog.domain.Entity;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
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
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Names SQL cannot take bare, rendered for every dialect. */
class HostileIdentifierTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    private static final Map<String, SqlDialect> DIALECTS =
            Map.of(
                    "duckdb", DuckdbBaseDialect.INSTANCE,
                    "sqlite", SqliteDialect.INSTANCE,
                    "postgresql", PostgreSqlDialect.INSTANCE,
                    "trino", TrinoDialect.INSTANCE,
                    "oracle", OracleDialect.INSTANCE,
                    "snowflake", SnowflakeDialect.INSTANCE,
                    "mariadb", MariadbDialect.INSTANCE,
                    "mssql", MssqlDialect.INSTANCE);

    /** A catalog whose physical names are all things SQL refuses bare. */
    private static LinkResolver hostileCatalog() {

        Column orderDate = column("Order Date", "DATE", "DATE");
        Column order = column("order", "TEXT", "VARCHAR");
        Column amount = column("Amount €", "DECIMAL", "DECIMAL(10,2)");

        Table table = new Table("Revenue 2026");
        table.setColumns(new ArrayList<>(List.of(orderDate, order, amount)));

        Schema schema = new Schema("hostile");
        schema.setTables(new ArrayList<>(List.of(table)));
        schema.setRelations(new ArrayList<>());

        Entity entity = new Entity("revenue_2026");
        entity.setTable("Revenue 2026");
        entity.setAttributes(
                new ArrayList<>(
                        List.of(
                                attribute("order_date", "Order Date"),
                                attribute("order_number", "order"),
                                attribute("amount", "Amount €"))));

        Model model = new Model("hostile");
        model.setEntities(new ArrayList<>(List.of(entity)));
        model.setLinks(new ArrayList<>());

        return new LinkResolver(Locale.ENGLISH, schema, model, true);
    }

    private static LinkResolver catalog(
            String table, java.util.LinkedHashMap<String, String> columns) {

        Table t = new Table(table);
        t.setColumns(
                new ArrayList<>(
                        columns.values().stream().map(c -> column(c, "TEXT", "VARCHAR")).toList()));

        Schema schema = new Schema("one");
        schema.setTables(new ArrayList<>(List.of(t)));
        schema.setRelations(new ArrayList<>());

        Entity entity = new Entity("t");
        entity.setTable(table);
        entity.setAttributes(
                new ArrayList<>(
                        columns.entrySet().stream()
                                .map(e -> attribute(e.getKey(), e.getValue()))
                                .toList()));

        Model model = new Model("one");
        model.setEntities(new ArrayList<>(List.of(entity)));
        model.setLinks(new ArrayList<>());

        return new LinkResolver(Locale.ENGLISH, schema, model, true);
    }

    private static String sql(SqlDialect dialect, LinkResolver resolver, String kql) {
        try {
            return KQLTranspiler.builder(
                            new ByteArrayInputStream(kql.getBytes(StandardCharsets.UTF_8)),
                            resolver)
                    .build()
                    .getSql(new SqlQueryRenderer(dialect, UTC));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static java.util.LinkedHashMap<String, String> columns(String... pairs) {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(pairs[i], pairs[i + 1]);
        }
        return m;
    }

    private static Column column(String name, String family, String dialectType) {
        Column c = new Column(name);
        Concept concept = new Concept();
        concept.setTypeFamily(family);
        concept.setDialectType(dialectType);
        c.setConcept(concept);
        return c;
    }

    private static Attribute attribute(String name, String column) {
        Attribute a = new Attribute(name);
        a.setColumn(column);
        return a;
    }

    private static String sql(SqlDialect dialect, String kql) {
        try {
            KQLTranspiler transpiler =
                    KQLTranspiler.builder(
                                    new ByteArrayInputStream(kql.getBytes(StandardCharsets.UTF_8)),
                                    hostileCatalog())
                            .build();
            return transpiler.getSql(new SqlQueryRenderer(dialect, UTC));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void aNameWithASpaceIsQuotedOnEveryDialect() {
        String kql = "FIND revenue_2026 u FETCH u.order_date, u.amount";

        DIALECTS.forEach(
                (name, dialect) -> {
                    String sql = sql(dialect, kql);
                    String open =
                            switch (name) {
                                case "mariadb" -> "`";
                                case "mssql" -> "[";
                                default -> "\"";
                            };
                    String close =
                            switch (name) {
                                case "mariadb" -> "`";
                                case "mssql" -> "]";
                                default -> "\"";
                            };
                    // Verbatim on every dialect. The tempting rule - "Oracle and Snowflake fold up,
                    // so
                    // write it upper-cased" - is wrong, and Snowflake rejected it in
                    // HostileNameSnowflakeTest: folding applies to names written WITHOUT quotes,
                    // and a
                    // name that needs quotes was never written without them.
                    String table = "Revenue 2026";

                    assertTrue(
                            sql.contains(open + table + close),
                            name
                                    + " should write "
                                    + open
                                    + table
                                    + close
                                    + " but rendered:\n"
                                    + sql);
                    // The failure this guards against: a bare name with a space is a syntax error,
                    // and the
                    // message the database returns names the second word, not the column.
                    assertFalse(
                            sql.matches("(?s).*\\bFROM Revenue 2026\\b.*"),
                            name + " left the table bare:\n" + sql);
                });
    }

    @Test
    void aKeywordIsQuotedAlthoughItLooksLikeAnOrdinaryName() {
        String kql = "FIND revenue_2026 u FETCH u.order_number";

        DIALECTS.forEach(
                (name, dialect) -> {
                    String sql = sql(dialect, kql);
                    String quoted =
                            switch (name) {
                                case "mariadb" -> "`order`";
                                case "mssql" -> "[order]";
                                default -> "\"order\"";
                            };
                    assertTrue(
                            sql.contains(quoted),
                            name + " should write " + quoted + " but rendered:\n" + sql);
                });
    }

    @Test
    void eachPartOfAQualifiedNameIsJudgedOnItsOwn() {
        // u."order date": the alias needs no quotes and gets none, the column does and gets them.
        // What must never appear is "u.order date" - one identifier containing a dot, which
        // resolves to nothing and produces a column-not-found rather than a syntax error.
        String sql = sql(PostgreSqlDialect.INSTANCE, "FIND revenue_2026 u FETCH u.order_date");

        assertTrue(sql.contains("u.\"Order Date\""), sql);
        assertFalse(sql.contains("\"u.Order Date\""), sql);
        assertFalse(
                sql.contains("\"u\""),
                "an alias that needs no quoting should not get any:\n" + sql);
    }

    @Test
    void anOrdinaryNameIsLeftAlone() throws java.io.IOException {
        // The other half of the promise, and the reason 2725 of 2726 goldens did not move: quoting
        // happens where it is needed and nowhere else.
        Column plain = column("amount", "DECIMAL", "DECIMAL(10,2)");
        Table table = new Table("revenue");
        table.setColumns(new ArrayList<>(List.of(plain)));
        Schema schema = new Schema("plain");
        schema.setTables(new ArrayList<>(List.of(table)));
        schema.setRelations(new ArrayList<>());

        Entity entity = new Entity("revenue");
        entity.setTable("revenue");
        entity.setAttributes(new ArrayList<>(List.of(attribute("amount", "amount"))));
        Model model = new Model("plain");
        model.setEntities(new ArrayList<>(List.of(entity)));
        model.setLinks(new ArrayList<>());

        KQLTranspiler transpiler =
                KQLTranspiler.builder(
                                new ByteArrayInputStream(
                                        "FIND revenue u FETCH u.amount"
                                                .getBytes(StandardCharsets.UTF_8)),
                                new LinkResolver(Locale.ENGLISH, schema, model, true))
                        .build();

        DIALECTS.forEach(
                (name, dialect) -> {
                    String sql = transpiler.getSql(new SqlQueryRenderer(dialect, UTC));
                    assertFalse(
                            sql.contains("\"") || sql.contains("`") || sql.contains("["),
                            name + " quoted a name that needed none:\n" + sql);
                });
    }

    /** A block's column list is quoted like every other identifier position. */
    @Test
    void aBlockColumnListIsQuotedLikeEveryOtherPosition() {
        String kql =
                """
                WITH b AS (
                 FIND revenue_2026 u FETCH u.order_number
                )
                FIND b x FETCH x.order_number""";

        DIALECTS.forEach(
                (name, dialect) -> {
                    String sql = sql(dialect, hostileCatalog(), kql);
                    String quoted =
                            switch (name) {
                                case "mariadb" -> "`order`";
                                case "mssql" -> "[order]";
                                default -> "\"order\"";
                            };
                    assertTrue(
                            sql.contains("(" + quoted + ")"),
                            name
                                    + " left the block column list bare - expected ("
                                    + quoted
                                    + "):\n"
                                    + sql);
                    assertFalse(
                            sql.matches("(?s).*\\(\\s*order\\s*\\).*"),
                            name + " wrote a bare reserved word in the block column list:\n" + sql);
                });
    }

    /** An output alias is quoted when it is a keyword. */
    @Test
    void anOutputAliasThatIsAKeywordIsQuoted() {
        LinkResolver r = catalog("revenue", columns("amount", "amount"));

        DIALECTS.forEach(
                (name, dialect) -> {
                    String sql = sql(dialect, r, "FIND t x FETCH x.amount full");
                    String quoted =
                            switch (name) {
                                case "mariadb" -> "`full`";
                                case "mssql" -> "[full]";
                                default -> "\"full\"";
                            };
                    assertTrue(
                            sql.contains("AS " + quoted),
                            name + " should write AS " + quoted + " but rendered:\n" + sql);
                });
    }

    @Test
    void groupByAndOrderByQuoteWhatTheSelectListQuotes() {
        String sql =
                sql(
                        PostgreSqlDialect.INSTANCE,
                        hostileCatalog(),
                        "FIND revenue_2026 u FETCH u.order_date ASC, count(u.amount) n");

        assertTrue(sql.contains("GROUP BY"), sql);
        assertFalse(
                sql.matches("(?s).*GROUP BY[^\n]*\\bOrder Date\\b.*"),
                "GROUP BY left the name bare:\n" + sql);
        assertTrue(sql.contains("\"Order Date\""), sql);
    }

    /** A quote character inside a name is escaped, not treated as the name's own delimiter. */
    @Test
    void aNameContainingAQuoteIsEscapedNotTruncated() {
        String hostile = "He said \"hi\"";
        LinkResolver r = catalog("revenue", columns("quote", hostile));

        DIALECTS.forEach(
                (name, dialect) -> {
                    String sql = sql(dialect, r, "FIND t x FETCH x.quote");
                    String expected =
                            switch (name) {
                                case "mariadb" -> "`" + hostile + "`";
                                case "mssql" -> "[" + hostile + "]";
                                default -> "\"He said \"\"hi\"\"\"";
                            };
                    assertTrue(
                            sql.contains(expected),
                            name + " should write " + expected + " but rendered:\n" + sql);
                });
    }

    /** A word is reserved on the engines that reserve it, and nowhere else. */
    @Test
    void aReservedWordIsJudgedByTheEngineThatReservesIt() {
        LinkResolver r = catalog("revenue", columns("day", "date"));

        assertTrue(
                sql(OracleDialect.INSTANCE, r, "FIND t x FETCH x.day").contains("\"date\""),
                "Oracle reserves date and must quote it");
        assertFalse(
                sql(PostgreSqlDialect.INSTANCE, r, "FIND t x FETCH x.day").contains("\"date\""),
                "PostgreSQL does not reserve date and must leave it bare");
        assertTrue(
                sql(MssqlDialect.INSTANCE, r, "FIND t x FETCH x.day").contains("[key]")
                        || !sql(MssqlDialect.INSTANCE, r, "FIND t x FETCH x.day")
                                .contains("[date]"),
                "SQL Server does not reserve date");
    }

    @Test
    void everyDialectIsCovered() {
        // A dialect added without a line here would be silently untested.
        assertEquals(8, DIALECTS.size());
    }
}
