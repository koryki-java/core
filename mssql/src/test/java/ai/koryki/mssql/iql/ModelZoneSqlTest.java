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
}
