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

package ai.koryki.duckdb;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ai.koryki.databases.cases.ListWithSqlResult;
import ai.koryki.databases.cases.StableFormat;
import ai.koryki.databases.northwind.duckdb.NorthwindDuckdb;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.LinkResolver;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.HeaderInfo;
import java.io.IOException;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Counting the rows of a block adds the key of its first source to the block. Where the block
 * returns another column under that name, the key needs a name of its own: with two of one name the
 * count read the other column.
 */
class BlockKeyNameEngineTest {

    private static Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> engine;

    @BeforeAll
    static void engine() {
        ZoneId utc = ZoneId.of("UTC");
        LinkResolver resolver = NorthwindService.resolver();
        engine =
                EngineBuilder.headers(
                                NorthwindDuckdb.<ListWithSqlResult<HeaderInfo>>northwind(utc),
                                resolver,
                                () -> new SqlQueryRenderer(utc))
                        .valueFormat(new StableFormat(Locale.ROOT))
                        .build();
    }

    private static long count(String kql) throws IOException {
        List<List<Object>> rows = engine.executeKQL(kql, ListWithSqlResult::new).getRows();
        assertEquals(1, rows.size(), kql);
        return Long.parseLong(String.valueOf(rows.get(0).get(0)));
    }

    /** The customers' names stand under the name of the key: 830 orders, not 89 customers. */
    @Test
    void theNameOfTheKeyIsTakenByAHeader() throws IOException {
        long orders = count("FIND orders o FETCH count(o)");
        String block = "WITH b AS (FIND orders o, o customers c FETCH c.company_name order_id) ";
        assertEquals(orders, count(block + "FIND b x FETCH count_distinct(x)"));
        assertEquals(orders, count(block + "FIND b x FETCH count(x)"));
    }

    /** The same column of another source, as in {@code FIND a, a b FETCH b.symbol symbol}. */
    @Test
    void theNameOfTheKeyIsTakenByAnotherSource() throws IOException {
        long lines = count("FIND order_details d FETCH count(d)");
        assertEquals(
                lines,
                count(
                        "WITH b AS (FIND orders o, o order_details d FETCH d.order_id order_id)"
                                + " FIND b x FETCH count(x)"));
    }

    /** Every branch that counts the block reads the one column added to it. */
    @Test
    void countedInTwoBranches() throws IOException {
        List<List<Object>> rows =
                engine.executeKQL(
                                "WITH b AS (FIND orders o, o customers c"
                                        + " FETCH c.company_name order_id, o.freight freight)"
                                        + " FIND b x FETCH 'all' part, count_distinct(x) n"
                                        + " UNIONALL FIND b y FETCH 'again' part, count_distinct(y) n",
                                ListWithSqlResult::new)
                        .getRows();
        assertEquals(2, rows.size());
        assertEquals(rows.get(0).get(1), rows.get(1).get(1));
        assertEquals(
                String.valueOf(count("FIND orders o FETCH count(o)")),
                String.valueOf(rows.get(0).get(1)));
    }

    /** Through a second block, which has to hand on the renamed key. */
    @Test
    void throughABlockOfABlock() throws IOException {
        assertEquals(
                count("FIND orders o FETCH count(o)"),
                count(
                        "WITH a AS (FIND orders o, o customers c FETCH c.company_name order_id),"
                                + " b AS (FIND a x FETCH x.order_id order_id)"
                                + " FIND b y FETCH count_distinct(y)"));
    }
}
