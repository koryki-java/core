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
package ai.koryki.postgresql.northwind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import ai.koryki.databases.cases.BaseEngineTest;
import ai.koryki.databases.cases.ListWithSqlResult;
import ai.koryki.databases.cases.StableFormat;
import ai.koryki.databases.cases.TestUtil;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.HeaderInfo;
import ai.koryki.postgresql.PostgreSQLUnavailable;
import ai.koryki.postgresql.iql.SqlQueryRenderer;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@PostgreSQLUnavailable
public class PostgreSQLEngineTest extends BaseEngineTest<HeaderInfo> {

    @Override
    protected String schema() {
        return "northwind";
    }

    // The parse_* fixtures are dialect-specific here (their own format masks) and therefore live
    // in the module, not in the shared corpus.
    @Override
    protected Path localQueries() {
        return Path.of("src/test/resources/ai/koryki/postgresql/queries/northwind");
    }

    @Override
    protected Path localExpectedCsv() {
        return Path.of("src/test/resources/ai/koryki/postgresql/expected/northwind/csv");
    }

    @Override
    protected Path localExpectedSql() {
        return Path.of("src/test/resources/ai/koryki/postgresql/expected/northwind/sql");
    }

    public PostgreSQLEngineTest() {
        super("postgresql", true);
    }

    @BeforeAll
    public void readNorthwindDB() throws IOException, SQLException {
        engine =
                EngineBuilder.headers(
                                new NorthwindPostgresql<ListWithSqlResult<HeaderInfo>>(),
                                NorthwindService.resolver(),
                                () -> new SqlQueryRenderer(java.time.ZoneId.of("UTC")))
                        .valueFormat(new StableFormat(Locale.ROOT))
                        .build();
    }

    @Test
    public void testSingleFile() throws IOException {
        Path kql = queriesRoot().resolve("join/join_composite_key.kql");
        TestUtil.test(kql, suffix(), engine, queriesRoot(), expectedCsv(), expectedSql());
    }

    /** Customers live in 21 countries, two of which have employees too: UK and USA. */
    @Test
    public void minusLeavesWhatOnlyTheFirstQueryReturns() {
        List<String> countries =
                engine
                        .executeKQL(
                                "FIND customers c FETCH c.country n "
                                        + "MINUS FIND employees e FETCH e.country n",
                                ListWithSqlResult::new)
                        .getRows()
                        .stream()
                        .map(r -> String.valueOf(r.get(0)))
                        .toList();
        assertEquals(19, countries.size(), countries.toString());
        assertFalse(countries.contains("UK") || countries.contains("USA"), countries.toString());
    }
}
