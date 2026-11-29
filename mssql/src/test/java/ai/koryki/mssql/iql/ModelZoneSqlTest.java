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
package ai.koryki.mssql.iql;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.KorykiaiException;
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
 * The SQL Mssql writes for a non-UTC model zone, checked without a server (no database of this kind
 * is needed to run it): the model zone reaches {@code now()}, {@code today()}, an INSTANT column
 * that a calendar function reads and a declared wall-clock, and never a DATE. The values these
 * produce are checked against a live database by {@code ModelZoneTest}, which skips where there is
 * none.
 */
class ModelZoneSqlTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ZoneId EAST = ZoneId.of("Pacific/Kiritimati");
    private static final String NR1 = "FIND check_temporal c FILTER c.nr = 1 FETCH ";
    private static LinkResolver resolver;

    @BeforeAll
    static void setUp() throws IOException {
        String db = "/ai/koryki/mssql/databases/temporal";
        Locale l = Locale.ENGLISH;
        resolver =
                new LinkResolver(
                        l, CatalogLoader.db(db), CatalogLoader.model(db + "/model", l), true);
    }

    private static String sql(ZoneId zone, String fetch) {
        return KQLTranspiler.builder(NR1 + fetch, resolver)
                .functions(MssqlDialect.INSTANCE.getFunctionRenderer())
                .build()
                .getSql(new SqlQueryRenderer(MssqlDialect.INSTANCE, zone));
    }

    private static final String EAST_NAME = "AT TIME ZONE 'Line Islands Standard Time'";

    @Test
    void nowAndTodayAreWrittenInTheModelZone() {
        assertTrue(
                sql(UTC, "now() n").contains("SWITCHOFFSET(SYSDATETIMEOFFSET(), '+00:00')"),
                "UTC needs no time-zone name");
        assertTrue(sql(EAST, "now() n").contains("SYSDATETIMEOFFSET() " + EAST_NAME));
        String today = sql(EAST, "today() d");
        assertTrue(today.contains(EAST_NAME) && today.contains("AS DATE"), today);
    }

    /** GETDATE() and CURRENT_TIMESTAMP are the server's own zone: they must not be used. */
    @Test
    void theServersOwnClockIsNotUsed() {
        for (String fn : new String[] {"now() n", "clock_now() n", "today() d"}) {
            String sql = sql(EAST, fn);
            assertFalse(sql.contains("GETDATE"), sql);
            assertFalse(sql.contains("CURRENT_TIMESTAMP"), sql);
        }
    }

    @Test
    void anInstantIsReadInTheModelZoneOnlyWhereACalendarFunctionNeedsIt() {
        assertFalse(sql(EAST, "c.timestamp_zoned").contains("AT TIME ZONE"), "a bare instant");
        assertTrue(sql(EAST, "hour(c.timestamp_zoned) h").contains(EAST_NAME));
        assertTrue(sql(EAST, "c.timestamp_zoned + 1h").contains(EAST_NAME));
    }

    @Test
    void aDeclaredWallClockIsConvertedFromItsZoneIntoTheModelZone() {
        String sql = sql(EAST, "c.ts_new_york");
        assertTrue(sql.contains("AT TIME ZONE 'Eastern Standard Time'"), sql);
        assertTrue(sql.contains(EAST_NAME), sql);
    }

    @Test
    void aDateIsNeverConverted() {
        assertFalse(sql(EAST, "c.date_new_york").contains("AT TIME ZONE"));
        assertFalse(sql(EAST, "c.date_date").contains("AT TIME ZONE"));
    }

    /** SQL Server wants Windows names; a zone without one is refused, not guessed at. */
    @Test
    void aZoneWithoutAWindowsNameIsRefused() {
        KorykiaiException e =
                assertThrows(
                        KorykiaiException.class, () -> sql(ZoneId.of("Asia/Kathmandu"), "now() n"));
        assertTrue(e.getMessage().contains("no Windows time-zone name"), e.getMessage());
    }

    private static String query(ZoneId zone, String kql) {
        return KQLTranspiler.builder(kql, resolver)
                .functions(MssqlDialect.INSTANCE.getFunctionRenderer())
                .build()
                .getSql(new SqlQueryRenderer(MssqlDialect.INSTANCE, zone));
    }

    /**
     * T-SQL compares a {@code datetimeoffset} with a {@code datetime2} as if the second carried
     * +00:00, which is right in UTC and wrong by the zone's offset anywhere else. A wall-clock
     * that is not a literal (a column, an expression) therefore gets the model zone's offset
     * before it meets an instant, from either side; a literal already has it.
     */
    @Test
    void anInstantComparedWithAWallClockColumnIsComparedOnTheSameInstant() {
        for (String kql :
                new String[] {
                    "FIND check_temporal c FILTER c.timestamp_zoned >= c.timestamp_timestamp"
                            + " FETCH c.nr",
                    "FIND check_temporal c FILTER c.timestamp_timestamp <= c.timestamp_zoned"
                            + " FETCH c.nr"
                }) {
            String sql = query(EAST, kql);
            assertTrue(
                    sql.contains("CAST(c.timestamp_timestamp AS datetime2) " + EAST_NAME), sql);
            assertFalse(
                    query(UTC, kql).contains("AT TIME ZONE"),
                    "UTC is what T-SQL assumes, nothing to add");
        }
    }

    /**
     * A point in time that a function reads is read in the model zone whatever the argument is:
     * not only a bare column, but {@code coalesce(..)}, {@code max(..)} and the like. An argument
     * left alone would be read with the offset it was stored with.
     */
    @Test
    void aPointInTimeInANestedArgumentIsReadInTheModelZone() {
        for (String arg :
                new String[] {
                    "hour(coalesce(c.timestamp_zoned, c.timestamp_zoned)) h",
                    "hour(max(c.timestamp_zoned)) h"
                }) {
            String sql = query(EAST, "FIND check_temporal c FETCH " + arg);
            assertTrue(sql.contains(EAST_NAME), arg + ": " + sql);
        }
    }

    /**
     * A wall-clock in a zone that repeats an hour is read as the first of its two instants: the
     * conversion is tried an hour earlier and kept when it lands on the same wall-clock again.
     * SQL Server converts the repeated hour to the standard-time offset on its own; the rule makes
     * it the same one every engine gives.
     */
    @Test
    void aDeclaredWallClockOfARepeatingZoneIsReadAsItsFirstOccurrence() {
        String sql = sql(UTC, "c.ts_new_york");
        assertTrue(sql.contains("CASE WHEN"), sql);
        assertTrue(sql.contains("DATEADD(HOUR, -1"), sql);
        // a zone that never repeats an hour has nothing to decide
        assertFalse(
                sql(UTC, "to_utc(c.ts_diff_base, 'Asia/Kolkata')").contains("CASE WHEN"),
                "Asia/Kolkata has no daylight saving time");
    }
}
