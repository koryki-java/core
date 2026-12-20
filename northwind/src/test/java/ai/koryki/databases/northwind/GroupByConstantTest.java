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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindDuckdb;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.Generator;
import ai.koryki.kql.HeaderInfo;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * GROUP BY holds only what reads the rows: a constant or an uncorrelated scalar subquery next to an
 * aggregate has one value for the whole result and groups nothing.
 *
 * <p>Both used to land in GROUP BY. An integer literal there is a column position to DuckDB, so
 * {@code 0} failed ("GROUP BY term out of range") and {@code 2} silently grouped by the second
 * column; and any GROUP BY made an aggregate over no rows return no row instead of one.
 */
class GroupByConstantTest {

    private static final Pattern GROUP_BY =
            Pattern.compile("(?s)\\bGROUP BY\\b(.*?)(?:\\bHAVING\\b|\\bORDER BY\\b|\\bLIMIT\\b|$)");

    private static Generator<HeaderInfo> generator;
    private static Connection connection;

    @BeforeAll
    static void open() {
        generator =
                new Generator<>(
                        NorthwindService.resolver(Locale.ENGLISH),
                        () -> new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")),
                        HeaderInfo::new);
        connection = NorthwindDuckdb.fromResource(NorthwindDuckdb.DUCKDB);
    }

    @AfterAll
    static void close() throws SQLException {
        connection.close();
    }

    @Test
    void anIntegerConstantNextToAnAggregateIsNoGroupingKey() throws SQLException {
        String kql = "FIND products p, p categories c FETCH c.category_name, count(p) n, 0 z";
        List<List<Object>> rows = run(kql);

        assertEquals(List.of("c.category_name"), groupKeys(kql));
        assertEquals(
                withoutLastColumn(rows),
                run("FIND products p, p categories c FETCH c.category_name, count(p) n"));
        assertTrue(
                rows.stream().allMatch(r -> ((Number) r.get(2)).intValue() == 0), rows.toString());
    }

    /** {@code GROUP BY 2} would group by the count: no error, just other rows. */
    @Test
    void anIntegerConstantDoesNotTurnIntoAColumnPosition() throws SQLException {
        String kql = "FIND products p, p categories c FETCH c.category_name, count(p) n, 2 z";

        assertEquals(List.of("c.category_name"), groupKeys(kql));
        assertEquals(
                withoutLastColumn(run(kql)),
                run("FIND products p, p categories c FETCH c.category_name, count(p) n"));
    }

    @Test
    void aTextConstantIsNoGroupingKey() throws SQLException {
        String kql = "FIND products p, p categories c FETCH c.category_name, 'all' tag, count(p) n";

        assertEquals(List.of("c.category_name"), groupKeys(kql));
        assertEquals(
                run("FIND products p, p categories c FETCH c.category_name, count(p) n").size(),
                run(kql).size());
    }

    @Test
    void anExpressionOfConstantsIsNoGroupingKey() throws SQLException {
        String kql = "FIND products p, p categories c FETCH c.category_name, 2 * 3 six, count(p) n";

        assertEquals(List.of("c.category_name"), groupKeys(kql));
        assertEquals(
                run("FIND products p, p categories c FETCH c.category_name, count(p) n").size(),
                run(kql).size());
    }

    /** Only constants beside the aggregate: no GROUP BY at all, so one row. */
    @Test
    void onlyConstantsBesideAnAggregateMeanOneRow() throws SQLException {
        String kql = "FIND products p FETCH 1 one, count(p) n";

        assertFalse(sql(kql).contains("GROUP BY"), sql(kql));
        assertEquals(List.of(List.of(1L, 77L)), numbers(run(kql)));
    }

    /**
     * An aggregate over no rows is one row; a GROUP BY on the scalar subquery turned it into none.
     */
    @Test
    void aScalarSubqueryBesideAnAggregateKeepsTheOneRowOverNoRows() throws SQLException {
        String kql =
                "FIND products p FILTER p.unit_price < 0"
                        + " FETCH count(p) n, (FIND categories c2 FETCH count(c2)) categories";

        assertFalse(sql(kql).contains("GROUP BY"), sql(kql));
        assertEquals(List.of(List.of(0L, categories())), numbers(run(kql)));
    }

    @Test
    void aScalarSubqueryBesideAnAggregateIsNoGroupingKey() throws SQLException {
        String kql =
                "FIND products p, p categories c"
                        + " FETCH c.category_name, count(p) * 100.0 / (FIND products p2 FETCH count(p2)) share,"
                        + " (FIND products p3 FETCH count(p3)) total";

        assertEquals(List.of("c.category_name"), groupKeys(kql));
        assertEquals(
                run("FIND products p, p categories c FETCH c.category_name, count(p) n").size(),
                run(kql).size());
    }

    /** What reads the rows still groups, also when a constant is part of it. */
    @Test
    void anExpressionThatReadsTheRowsStillGroups() throws SQLException {
        String kql =
                "FIND products p, p categories c FETCH concat(upper(c.category_name), '!') name, count(p) n";

        String sql = sql(kql);
        assertTrue(
                sql.substring(sql.lastIndexOf("GROUP BY"))
                        .contains("concat(upper(c.category_name), '!')"),
                sql);
        assertEquals(
                run("FIND products p, p categories c FETCH c.category_name, count(p) n").size(),
                run(kql).size());
    }

    /** The columns of a query block are fields of its alias, and group like any other. */
    @Test
    void aColumnOfAQueryBlockStillGroups() throws SQLException {
        String kql =
                "WITH n AS (FIND products p, p categories c FETCH c.category_name cat, p.unit_price price)"
                        + " FIND n x FETCH x.cat, 0 z, max(x.price) top";

        assertEquals(List.of("x.cat"), groupKeys(kql));
        assertEquals(
                run("FIND products p, p categories c FETCH c.category_name, count(p) n").size(),
                run(kql).size());
    }

    private static long categories() throws SQLException {
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery("SELECT count(*) FROM categories")) {
            r.next();
            return r.getLong(1);
        }
    }

    private static String sql(String kql) {
        return generator.toSql(kql);
    }

    /** The GROUP BY entries of the outermost select, as written. */
    private static List<String> groupKeys(String kql) {
        String sql = sql(kql);
        int last = sql.lastIndexOf("GROUP BY");
        if (last < 0) {
            return List.of();
        }
        Matcher m = GROUP_BY.matcher(sql.substring(last));
        assertTrue(m.find(), sql);
        List<String> keys = new ArrayList<>();
        for (String k : m.group(1).split(",")) {
            if (!k.isBlank()) {
                keys.add(k.strip());
            }
        }
        return keys;
    }

    private static List<List<Object>> run(String kql) throws SQLException {
        String sql = sql(kql);
        List<List<Object>> rows = new ArrayList<>();
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(sql)) {
            ResultSetMetaData md = r.getMetaData();
            while (r.next()) {
                List<Object> row = new ArrayList<>();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    row.add(r.getObject(i));
                }
                rows.add(row);
            }
        }
        rows.sort((a, b) -> String.valueOf(a).compareTo(String.valueOf(b)));
        return rows;
    }

    private static List<List<Object>> withoutLastColumn(List<List<Object>> rows) {
        return rows.stream().map(r -> r.subList(0, r.size() - 1)).toList();
    }

    /** Whole numbers as long, whatever width the driver hands them out in. */
    private static List<List<Long>> numbers(List<List<Object>> rows) {
        return rows.stream()
                .map(r -> r.stream().map(v -> ((Number) v).longValue()).toList())
                .toList();
    }
}
