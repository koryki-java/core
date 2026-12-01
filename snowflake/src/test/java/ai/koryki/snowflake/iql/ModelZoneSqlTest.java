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

    private static String query(ZoneId zone, String kql) {
        return KQLTranspiler.builder(kql, resolver)
                .functions(SnowflakeDialect.INSTANCE.getFunctionRenderer())
                .build()
                .getSql(new SqlQueryRenderer(SnowflakeDialect.INSTANCE, zone));
    }

    /**
     * A point in time that a function reads is read in the model zone whatever the argument is, not
     * only when it is a bare column.
     */
    @Test
    void aPointInTimeInANestedArgumentIsReadInTheModelZone() {
        for (String arg :
                new String[] {
                    "hour(coalesce(c.timestamp_zoned, c.timestamp_zoned)) h",
                    "hour(max(c.timestamp_zoned)) h"
                }) {
            String sql = query(EAST, "FIND check_temporal c FETCH " + arg);
            assertTrue(sql.contains("CONVERT_TIMEZONE('Pacific/Kiritimati'"), arg + ": " + sql);
        }
    }

    /**
     * A wall-clock in a zone that repeats an hour is read as the first of its two instants: the
     * conversion is tried an hour earlier and kept when it lands on the same wall-clock again.
     * Which of the two the engine takes on its own is not measured here (there is no account to
     * measure on), and the rule does not depend on it. A zone that never repeats an hour has
     * nothing to decide.
     */
    @Test
    void aDeclaredWallClockOfARepeatingZoneIsReadAsItsFirstOccurrence() {
        String sql = sql(UTC, "c.ts_new_york");
        assertTrue(sql.contains("CASE WHEN"), sql);
        assertTrue(sql.contains("DATEADD(HOUR, -1"), sql);
        assertFalse(
                sql(UTC, "to_utc(c.ts_diff_base, 'Asia/Kolkata')").contains("CASE WHEN"),
                "Asia/Kolkata has no daylight saving time");
    }

    /** The declared zone is the model zone: nothing to convert, nothing to decide. */
    @Test
    void aWallClockInTheModelZoneIsLeftAlone() {
        String sql = sql(ZoneId.of("America/New_York"), "c.ts_new_york");
        assertFalse(sql.contains("CONVERT_TIMEZONE"), sql);
        assertFalse(sql.contains("CASE WHEN"), sql);
    }
}
