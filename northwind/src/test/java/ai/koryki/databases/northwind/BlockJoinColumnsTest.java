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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.RangeException;
import ai.koryki.databases.northwind.duckdb.NorthwindDuckdb;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.validate.Violation;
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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Written-out columns of a join to a block name what the block returns.
 *
 * <p>They used to be looked up on the entity the block leads with only. A column of another source
 * of the block, or a renamed one, was unknown; a column both have was added to the block a second
 * time and split its groups, without an error; and a block that leads with another block could not
 * be joined at all. {@code CROSS} with the condition in FILTER always worked, so it says here which
 * rows are right.
 */
class BlockJoinColumnsTest {

    /** Orders and customers per country: neither leads with an entity that has both columns. */
    private static final String PER_COUNTRY =
            """
            WITH a AS (FIND orders o, o customers c FETCH c.country country, count(o) n),
            b AS (FIND customers k FETCH k.country country, count(k) m)
            """;

    /** A block that leads with a block that leads with orders. */
    private static final String CHAIN =
            """
            WITH base AS (FIND orders o FETCH o.customer_id cust, o.freight freight),
            a AS (FIND base s FETCH s.cust buyer, sum(s.freight) f)
            """;

    private static Generator<HeaderInfo> generator;
    private static Connection connection;

    @BeforeAll
    static void open() {
        generator = generator(Locale.ENGLISH);
        connection = NorthwindDuckdb.fromResource(NorthwindDuckdb.DUCKDB);
    }

    private static Generator<HeaderInfo> generator(Locale locale) {
        return new Generator<>(
                NorthwindService.resolver(locale),
                () -> new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")),
                HeaderInfo::new);
    }

    @AfterAll
    static void close() throws SQLException {
        connection.close();
    }

    @Test
    void aColumnOfALinkedEntityJoinsTwoBlocks() throws SQLException {
        String fetch = "\nFETCH x.country country ASC, x.n n, y.m m";
        List<List<Object>> right =
                run(PER_COUNTRY + "FIND a x, x CROSS b y FILTER x.country = y.country" + fetch);

        assertFalse(right.isEmpty());
        assertEquals(right, run(PER_COUNTRY + "FIND a x, x b y [country]" + fetch));
        assertEquals(right, run(PER_COUNTRY + "FIND a x, x [country = country] b y" + fetch));
    }

    @Test
    void aBlockJoinsAnEntityByAColumnOfALinkedEntity() throws SQLException {
        String fetch = "\nFETCH z.company_name name ASC, x.n n";
        assertEquals(
                run(
                        PER_COUNTRY
                                + "FIND customers z, z CROSS a x FILTER z.country = x.country"
                                + fetch),
                run(PER_COUNTRY + "FIND customers z, z a x [country]" + fetch));
    }

    @Test
    void aRenamedColumnIsNamedAsTheBlockReturnsIt() throws SQLException {
        String block = "WITH a AS (FIND orders o FETCH o.customer_id cust, sum(o.freight) f)\n";
        String fetch = "\nFETCH k.company_name name ASC, x.f f";
        List<List<Object>> right =
                run(block + "FIND customers k, k CROSS a x FILTER k.customer_id = x.cust" + fetch);

        assertEquals(right, run(block + "FIND customers k, k a x [customer_id = cust]" + fetch));
        // and, as before, by the name it has on the entity the block leads with
        assertEquals(right, run(block + "FIND customers k, k a x [customer_id]" + fetch));
    }

    /** employees has a city as well: the block returned it too, and counted per pair of cities. */
    @Test
    void aColumnBothEntitiesHaveDoesNotSplitTheGroups() throws SQLException {
        String block =
                """
                WITH a AS (FIND employees e, e orders o, o customers c FETCH c.city city, count(o) n)
                """;
        String fetch = "\nFETCH z.company_name name ASC 1, x.n n ASC 2";
        List<List<Object>> right =
                run(block + "FIND customers z, z CROSS a x FILTER z.city = x.city" + fetch);

        assertFalse(right.isEmpty());
        assertEquals(right, run(block + "FIND customers z, z a x [city]" + fetch));
    }

    @Test
    void aBlockThatLeadsWithABlockIsJoined() throws SQLException {
        String fetch = "\nFETCH k.company_name name ASC, x.f f";
        List<List<Object>> right =
                run(CHAIN + "FIND customers k, k CROSS a x FILTER k.customer_id = x.buyer" + fetch);

        assertFalse(right.isEmpty());
        assertEquals(right, run(CHAIN + "FIND customers k, k a x [customer_id = buyer]" + fetch));
        assertEquals(right, run(CHAIN + "FIND customers k, k VIA same_customer a x" + fetch));
        assertEquals(right, run(CHAIN + "FIND customers k, k a x" + fetch));
    }

    /** Adding the column to the blocks in between would change what they group by. */
    @Test
    void aBlockThatLeadsWithABlockSaysWhichColumnIsMissing() {
        String kql =
                """
                WITH base AS (FIND orders o FETCH o.ship_country country, o.freight freight),
                a AS (FIND base s FETCH s.country country, sum(s.freight) f)
                FIND customers k, k VIA same_customer a x
                FETCH k.company_name, x.f f
                """;
        RangeException e = assertThrows(RangeException.class, () -> generator.toSql(kql));
        assertTrue(
                e.getMessage().contains("block 'a' does not return customer_id of orders"),
                e.getMessage());
    }

    /** Two columns of one name: DuckDB takes the first, other databases refuse the query. */
    @Test
    void aColumnALinkAddsGetsAFreeName() throws SQLException {
        String kql =
                """
                WITH a AS (FIND orders o, o customers c FETCH c.customer_id customer_id, count(o) n)
                FIND customers k, k VIA same_customer a x
                FETCH k.company_name name ASC, x.n n
                """;
        assertTrue(generator.toSql(kql).contains("a (customer_id, n, customer_id_2)"), kql);
        assertEquals(
                run("FIND customers k, k orders o FETCH k.company_name name ASC, count(o) n"),
                run(kql));
    }

    @Test
    void aBlockInExistsIsComparedByItsColumns() throws SQLException {
        String block =
                """
                WITH big AS (FIND orders o, o customers c FILTER count(o) > 20
                FETCH c.country land, count(o) n)
                """;
        String fetch = "\nFETCH k.company_name name ASC";
        List<List<Object>> right =
                run(
                        block
                                + "FIND customers k FILTER k.country IN (FIND big x FETCH x.land)"
                                + fetch);

        assertFalse(right.isEmpty());
        assertEquals(
                right,
                run(block + "FIND customers k FILTER EXISTS (k [country = land] big b)" + fetch));
    }

    /** In the German catalog every column has another name than in the database. */
    @Test
    void aHeaderIsTheNameInTheSqlWhateverTheModelCallsTheColumn() throws SQLException {
        String right = "FIND customers k, k orders o FETCH k.company_name name ASC, count(o) n";
        for (String fetch :
                List.of(
                        "o.kunden_id kunden_id", // the model's name as the header
                        "o.kunden_id", // none: named as the database names it
                        "o.versand_land customer_id, o.kunden_id k", // the database's name is taken
                        "o.kunden_id customer_id")) {
            String kql =
                    "WITH a AS (FIND bestellungen o FETCH "
                            + fetch
                            + ", count(o) n)\n"
                            + "FIND kunden k, k VIA gleicher_kunde a x\n"
                            + "FETCH k.firma name ASC, sum(x.n) n";
            assertEquals(text(run(right)), text(rows(generator(Locale.GERMAN).toSql(kql))), kql);
        }
        // written out: the name the block returns, the model's or, as before, the database's
        for (String join : List.of("[kunden_id]", "[kunden_id = customer_id]")) {
            String kql =
                    "WITH a AS (FIND bestellungen o FETCH o.kunden_id, count(o) n)\n"
                            + "FIND kunden k, k a x "
                            + join
                            + "\nFETCH k.firma name ASC, x.n n";
            assertEquals(text(run(right)), text(rows(generator(Locale.GERMAN).toSql(kql))), kql);
        }
    }

    /** orders has the column, but its model leaves it to the link: accepted in EXISTS as before. */
    @Test
    void aColumnTheModelLeavesOutStaysPossibleInExists() throws SQLException {
        String kql =
                """
                WITH a AS (FIND employees e FETCH e.employee_id employee_id)
                FIND orders z FILTER EXISTS (z [employee_id] a x) FETCH count(z) n
                """;
        assertEquals(run("FIND orders z FETCH count(z) n"), run(kql));
    }

    @Test
    void anUnknownColumnNamesTheBlockAndWhatItReturns() {
        for (String join :
                List.of("FIND a x, x b y [contry]", "FIND b y FILTER EXISTS (y [contry] a x)")) {
            List<Violation> v = generator.validateKQL(PER_COUNTRY + join + "\nFETCH y.m m");
            assertFalse(v.isEmpty());
            assertTrue(
                    v.stream()
                            .anyMatch(
                                    x ->
                                            x.toString()
                                                    .contains(
                                                            "unknown column 'contry': block 'a'"
                                                                    + " returns country, n")),
                    v.toString());
        }
    }

    /** The rows in one order: a query without a complete ORDER BY may return them in any. */
    private static List<List<Object>> run(String kql) throws SQLException {
        return rows(generator.toSql(kql));
    }

    private static List<List<Object>> rows(String sql) throws SQLException {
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

    /** As text: the sum of a count is of another number type than the count. */
    private static String text(List<List<Object>> rows) {
        return rows.toString();
    }
}
