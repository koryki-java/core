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
package ai.koryki.snowflake.iql;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.kql.KQLTranspiler;
import java.io.IOException;
import java.time.ZoneId;
import java.util.Locale;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The SQL Snowflake writes for a non-UTC model zone, checked without a server (no database of this
 * kind is needed to run it): the model zone reaches {@code now()}, {@code today()}, an INSTANT
 * column that a calendar function reads and a declared wall-clock, and never a DATE. The values
 * these produce are checked against a live database by {@code ModelZoneTest}, which skips where
 * there is none.
 */
class ModelZoneSqlTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ZoneId EAST = ZoneId.of("Pacific/Kiritimati");
    private static final String NR1 = "FIND check_temporal c FILTER c.nr = 1 FETCH ";
    private static LinkResolver resolver;

    @BeforeAll
    static void setUp() throws IOException {
        String db = "/ai/koryki/snowflake/databases/temporal";
        Locale l = Locale.ENGLISH;
        resolver =
                new LinkResolver(
                        l, CatalogLoader.db(db), CatalogLoader.model(db + "/model", l), true);
    }

    private static String sql(ZoneId zone, String fetch) {
        return KQLTranspiler.builder(NR1 + fetch, resolver)
                .functions(SnowflakeDialect.INSTANCE.getFunctionRenderer())
                .build()
                .getSql(new SqlQueryRenderer(SnowflakeDialect.INSTANCE, zone));
    }

    @Test
    void nowAndTodayAreWrittenInTheModelZone() {
        assertTrue(
                sql(UTC, "now() n").contains("CONVERT_TIMEZONE('UTC', CURRENT_TIMESTAMP)"),
                sql(UTC, "now() n"));
        assertTrue(
                sql(EAST, "now() n")
                        .contains("CONVERT_TIMEZONE('Pacific/Kiritimati', CURRENT_TIMESTAMP)"));
        String today = sql(EAST, "today() d");
        assertTrue(today.contains("CONVERT_TIMEZONE('Pacific/Kiritimati'"), today);
        assertTrue(today.contains("AS DATE"), today);
    }

    @Test
    void anInstantIsReadInTheModelZoneOnlyWhereACalendarFunctionNeedsIt() {
        assertFalse(sql(EAST, "c.timestamp_zoned").contains("CONVERT_TIMEZONE"), "a bare instant");
        assertTrue(sql(EAST, "hour(c.timestamp_zoned) h").contains("CONVERT_TIMEZONE"));
        assertTrue(sql(EAST, "c.timestamp_zoned + 1h").contains("CONVERT_TIMEZONE"));
    }

    @Test
    void aDeclaredWallClockIsConvertedFromItsZoneIntoTheModelZone() {
        String sql = sql(EAST, "c.ts_new_york");
        assertTrue(sql.contains("America/New_York"), sql);
        assertTrue(sql.contains("Pacific/Kiritimati"), sql);
    }

    @Test
    void aDateIsNeverConverted() {
        assertFalse(sql(EAST, "c.date_new_york").contains("CONVERT_TIMEZONE"));
        assertFalse(sql(EAST, "c.date_date").contains("CONVERT_TIMEZONE"));
    }
}
