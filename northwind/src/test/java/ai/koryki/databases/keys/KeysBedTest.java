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
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.catalog.Tables;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.validate.Violation;
import ai.koryki.kql.KQLTranspiler;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Counting the rows of a table by the key its catalog states, over the bed {@code keys}. Each table
 * with a key has three rows and a unique key that is NULL in two of them, so counting by the wrong
 * key shows.
 */
class KeysBedTest {

    private static final String BED = "/ai/koryki/databases/keys";

    @ParameterizedTest
    @CsvSource({
        "check_key_primary, t, 3, 3",
        "check_key_unique, t, 3, 3",
        "check_key_none, t.name, 3, 2"
    })
    void rowsAreCountedByTheKeyThatIsNeverNullAndColumnsWithoutOne(
            String table, String counted, int count, int distinct) throws Exception {
        String sql =
                sql(
                        "FIND %s t FETCH count(%s) n, count_distinct(%s) m"
                                .formatted(table, counted, counted));

        try (InputStream script = KeysBedTest.class.getResourceAsStream(BED + "/keys.sql");
                Connection connection = DriverManager.getConnection("jdbc:duckdb:");
                Statement s = connection.createStatement()) {
            s.execute(new String(script.readAllBytes(), StandardCharsets.UTF_8));
            try (ResultSet rs = s.executeQuery(sql)) {
                rs.next();
                assertEquals(count, rs.getInt("n"), sql);
                assertEquals(distinct, rs.getInt("m"), sql);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "FIND check_key_none t FETCH count(t) n",
                "FIND check_key_none t FETCH count_distinct(t) n",
                "WITH b AS (FIND check_key_none x FETCH x.name f) FIND b t FETCH count(t) n"
            })
    void countingTheRowsOfATableWithoutAKeySaysWhatIsMissing(String kql) {
        List<Violation> violations = transpiler(kql).violations();

        assertEquals(1, violations.size(), violations.toString());
        assertEquals(
                "the rows of 't' cannot be counted: the catalog states no key for 'check_key_none'"
                        + " that is never null — count a column of it instead",
                violations.get(0).getMessage());
    }

    /** The bed's table without its other key, so that only the one over {@code code} is left. */
    @ParameterizedTest
    @CsvSource(
            quoteCharacter = '"',
            textBlock =
                    """
                    true, "the unique key (code) of 'check_key_unique' does not tell them apart, because code may be null"
                    ,     "the catalog does not say whether code in the unique key (code) of 'check_key_unique' may be null"
                    """)
    void aUniqueKeyThatMayBeNullSaysWhyItIsNotUsed(Boolean nullable, String reason) {
        Schema schema = CatalogLoader.db(BED);
        Table table = Tables.find(schema, "check_key_unique").orElseThrow();
        table.setUniqueKeys(List.of(List.of("code")));
        Tables.column(table, "code").orElseThrow().setNullable(nullable);

        List<Violation> violations =
                transpiler("FIND check_key_unique t FETCH count(t) n", schema).violations();

        assertEquals(1, violations.size(), violations.toString());
        String message = violations.get(0).getMessage();
        assertTrue(message.contains(reason), message);
    }

    private static String sql(String kql) {
        return transpiler(kql)
                .getSql(new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC")));
    }

    private static KQLTranspiler transpiler(String kql) {
        return transpiler(kql, CatalogLoader.db(BED));
    }

    private static KQLTranspiler transpiler(String kql, Schema schema) {
        LinkResolver resolver =
                new LinkResolver(
                        Locale.ENGLISH,
                        schema,
                        CatalogLoader.model(BED + "/model", Locale.ENGLISH),
                        true);
        return KQLTranspiler.builder(kql, resolver).build();
    }
}
