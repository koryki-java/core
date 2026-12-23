/*
 * Copyright 2025-2026 Johannes Zemlin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package ai.koryki.databases.northwind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindDuckdb;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.validate.Violation;
import ai.koryki.kql.Generator;
import ai.koryki.kql.HeaderInfo;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A query reads the columns of a block by the names the block gives them. The name a column had
 * before its header passed the validation, and only the database refused the query.
 */
class BlockColumnNamesTest {

    private static final String BLOCK =
            "WITH a AS (FIND orders o FETCH o.customer_id cust, o.freight)\n";

    private static final Generator<HeaderInfo> GENERATOR =
            new Generator<>(
                    NorthwindService.resolver(Locale.ENGLISH),
                    () -> new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")),
                    HeaderInfo::new);

    private static void refused(String kql) {
        List<Violation> violations = GENERATOR.validateKQL(kql);
        assertEquals(1, violations.size(), kql + "\n" + violations);
        assertTrue(
                violations.get(0).toString().contains("unknown header customer_id"),
                violations.toString());
        assertEquals(List.of("cust"), violations.get(0).getDidYouMean(), kql);
    }

    @Test
    void theNameBehindAHeaderIsUnknown() {
        refused(BLOCK + "FIND a x FETCH x.customer_id c");
        refused(BLOCK + "FIND a x FILTER x.customer_id = 'ALFKI' FETCH x.cust c");
        refused(BLOCK + "FIND a x FETCH count_distinct(x.customer_id) n");
    }

    @Test
    void theNameBehindAHeaderIsUnknownInABlockToo() {
        refused(
                "WITH a AS (FIND orders o FETCH o.customer_id cust),\n"
                        + "b AS (FIND a x FETCH x.customer_id c)\nFIND b y FETCH count(y.c) n");
    }

    @Test
    void theNamesOfTheBlockAreKnownAndRun() throws SQLException {
        for (String kql :
                List.of(
                        BLOCK + "FIND a x FETCH x.cust c, sum(x.freight) f",
                        // a link needs customer_id, and the block still returns it
                        BLOCK
                                + "FIND a x, x customers c FETCH c.company_name name, count(x.cust) n")) {
            assertEquals(List.of(), GENERATOR.validateKQL(kql), kql);
            try (Connection connection = NorthwindDuckdb.fromResource(NorthwindDuckdb.DUCKDB);
                    Statement statement = connection.createStatement();
                    ResultSet rows = statement.executeQuery(GENERATOR.toSql(kql))) {
                assertTrue(rows.next(), kql);
            }
        }
    }
}
