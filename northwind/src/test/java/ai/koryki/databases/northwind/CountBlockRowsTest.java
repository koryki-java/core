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

import ai.koryki.databases.northwind.duckdb.NorthwindDuckdb;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.Generator;
import ai.koryki.kql.HeaderInfo;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * {@code count(x)} of a block counts the rows the block returns.
 *
 * <p>It counted the key of the entity the block leads with, and added that key to the block when it
 * did not return it. In a block that groups, the database refused the query; in a {@code DISTINCT}
 * one there were suddenly more rows, without an error. The rows of the block, read one by one, say
 * here which number is right.
 */
class CountBlockRowsTest {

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

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            textBlock =
                    """
                    plain            | FIND orders o FETCH o.freight f
                    key returned     | FIND orders o FETCH o.order_id k, o.freight f
                    grouped          | FIND orders o FETCH o.customer_id f, count(o) n
                    group may be null| FIND orders o FETCH o.ship_region f, count(o) n
                    grouped by key   | FIND customers c, c orders o FETCH c.customer_id f, count(o) n
                    one total        | FIND orders o FETCH sum(o.freight) f
                    having           | FIND orders o FILTER count(o) > 10 FETCH o.customer_id f
                    distinct         | FIND orders o FETCH DISTINCT o.customer_id f
                    union            | FIND orders o FETCH o.ship_country f UNION FIND customers c FETCH c.country f
                    union all        | FIND orders o FETCH o.ship_country f UNIONALL FIND customers c FETCH c.country f
                    minus            | FIND customers c FETCH c.country f MINUS FIND employees e FETCH e.country f
                    intersect        | FIND customers c FETCH c.country f INTERSECT FIND employees e FETCH e.country f
                    grouped union    | FIND orders o FETCH o.ship_country f, count(o) n UNION FIND customers c FETCH c.country f, count(c) n
                    limit            | FIND orders o FETCH o.customer_id f, count(o) n DESC LIMIT 7
                    """)
    void countIsTheNumberOfRows(String name, String block) throws SQLException {
        check(block);
    }

    static void check(String block) throws SQLException {
        String with = "WITH b AS (" + block + ") ";
        long rows = rows(with + "FIND b x FETCH x.f f");
        assertEquals(rows, number(with + "FIND b x FETCH count(x) n"), "count");
        // through a block that hands the rows on, under another name
        assertEquals(
                rows,
                number(
                        with.stripTrailing()
                                + ", p AS (FIND b y FETCH y.f g) FIND p x FETCH count(x) n"),
                "count through a block");
    }

    @Test
    void aKeyRenamedTwiceIsStillFound() throws SQLException {
        assertEquals(
                91,
                number(
                        "WITH a AS (FIND customers c FETCH c.customer_id k), "
                                + "b AS (FIND a x FETCH x.k j) FIND b y FETCH count(y) n"));
    }

    /**
     * Different rows of a block that groups: by what it groups by, however often a join repeats
     * them.
     */
    @Test
    void differentRowsAreToldApartByTheGroup() throws SQLException {
        String b = "WITH b AS (FIND orders o FETCH %s o.customer_id customer_id%s) ";
        for (String with : List.of(b.formatted("", ", count(o) n"), b.formatted("DISTINCT", ""))) {
            assertEquals(89, number(with + "FIND b x FETCH count_distinct(x) n"), with);
            assertEquals(
                    89,
                    number(
                            with
                                    + "FIND b x, x orders o [customer_id] "
                                    + "FETCH count_distinct(x) n"),
                    with);
        }
    }

    /**
     * The new name of the key is not one of the entity: {@code count(o)} looked for {@code o.k}.
     */
    @Test
    void anEntityIsCountedNextToItsRenamedKey() throws SQLException {
        assertEquals(830, rows("FIND orders o FETCH o.order_id k, count(o) n"));
    }

    /** Subtotals are rows of the block too, although their key is null. */
    @Test
    void subtotalsAreCounted() throws SQLException {
        String with =
                "WITH b AS (FIND orders o FETCH o.ship_country c, o.order_id k, count(o) n ROLLUP) ";
        assertEquals(
                rows(with + "FIND b x FETCH x.k k"), number(with + "FIND b x FETCH count(x) n"));
    }

    /** The constant gets a free name, and the columns the query returns stay the same. */
    @Test
    void theConstantDoesNotShow() throws SQLException {
        String with = "WITH b AS (FIND orders o FETCH o.customer_id row_marker, count(o) n) ";
        assertEquals(89, number(with + "FIND b x FETCH count(x) n"));
        String sql = generator.toSql(with + "FIND b x FETCH count(x) n");
        assertEquals(true, sql.contains("row_marker_2"), sql);
    }

    /** A row an optional join did not find is none. */
    @Test
    void aMissingRowOfAnOptionalJoinCountsZero() throws SQLException {
        assertEquals(
                2,
                rows(
                        "WITH b AS (FIND orders o FETCH o.customer_id customer_id, count(o) n) "
                                + "FIND customers c, c+b x [customer_id] FILTER count(x) = 0 "
                                + "FETCH c.customer_id id"));
    }

    private static long number(String kql) throws SQLException {
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(generator.toSql(kql))) {
            r.next();
            return r.getLong(1);
        }
    }

    private static long rows(String kql) throws SQLException {
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(generator.toSql(kql))) {
            long n = 0;
            while (r.next()) {
                n++;
            }
            return n;
        }
    }
}
