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
package ai.koryki.databases.keys;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.catalog.CatalogLoader;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.KQLTranspiler;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Counting the rows of a table by the key its catalog states, over the bed {@code keys}. Each table
 * has three rows and a unique key that is NULL in two of them, so counting by the wrong key shows.
 */
class KeysBedTest {

    private static final String BED = "/ai/koryki/databases/keys";

    @ParameterizedTest
    @ValueSource(strings = {"check_key_primary", "check_key_unique"})
    void theRowsAreCountedByTheKeyThatIsNeverNull(String table) throws Exception {
        String sql = sql("FIND " + table + " t FETCH count(t) n, count_distinct(t) m");

        try (InputStream script = KeysBedTest.class.getResourceAsStream(BED + "/keys.sql");
                Connection connection = DriverManager.getConnection("jdbc:duckdb:");
                Statement s = connection.createStatement()) {
            s.execute(new String(script.readAllBytes(), StandardCharsets.UTF_8));
            try (ResultSet rs = s.executeQuery(sql)) {
                rs.next();
                assertEquals(3, rs.getInt("n"), sql);
                assertEquals(3, rs.getInt("m"), sql);
            }
        }
    }

    @Test
    void theRowsOfATableWithoutAKeyAreNotCounted() {
        assertThrows(KorykiaiException.class, () -> sql("FIND check_key_none t FETCH count(t) n"));
    }

    private static String sql(String kql) {
        LinkResolver resolver =
                new LinkResolver(
                        Locale.ENGLISH,
                        CatalogLoader.db(BED),
                        CatalogLoader.model(BED + "/model", Locale.ENGLISH),
                        true);
        return KQLTranspiler.builder(kql, resolver)
                .build()
                .getSql(new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")));
    }
}
