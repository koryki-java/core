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
package ai.koryki.iql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/**
 * A zone that never changes its clocks has no repeated and no skipped stretch, so reading a
 * wall-clock in it is the engine's own conversion, written without the {@code CASE} that finds the
 * first occurrence or repairs the gap.
 */
class ZoneShiftShorthandTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    private final SqlDialect dialect = new DuckdbBaseDialect();

    private String shifted(ZoneId from) {
        return dialect.shiftWallClock("c.ts", from, UTC);
    }

    private String plain(ZoneId from) {
        return dialect.zoneShiftTimestamp(
                "c.ts", dialect.zoneNameSql(from), dialect.zoneNameSql(UTC));
    }

    @Test
    void aZoneWithoutDaylightSavingTimeIsTheShortConversion() {
        for (String name :
                new String[] {
                    "Asia/Kolkata", // +05:30, a transition history but no rule
                    "Asia/Tokyo",
                    "Europe/Moscow", // gave up daylight saving time in 2014
                    "Pacific/Kiritimati",
                    "Pacific/Pago_Pago",
                    "Africa/Nairobi",
                    "+05:30",
                    "UTC"
                }) {
            ZoneId zone = ZoneId.of(name);
            assertEquals(0, SqlDialect.repeatedMinutes(zone), name);
            assertEquals(0, SqlDialect.skippedMinutes(zone), name);
            assertEquals(plain(zone), shifted(zone), name);
            assertFalse(shifted(zone).toUpperCase().contains("CASE"), name);
        }
    }

    @Test
    void aZoneWithDaylightSavingTimeChecksTheRepeatedAndTheSkippedStretch() {
        for (String name :
                new String[] {
                    "America/New_York",
                    "Europe/Berlin",
                    "Australia/Sydney",
                    "Australia/Lord_Howe", // a 30 minute change
                    "Europe/Dublin"
                }) {
            ZoneId zone = ZoneId.of(name);
            assertTrue(SqlDialect.repeatedMinutes(zone) > 0, name);
            assertTrue(SqlDialect.skippedMinutes(zone) > 0, name);
            assertTrue(shifted(zone).toUpperCase().contains("CASE"), name);
        }
    }

    @Test
    void theShortConversionIsShorterThanTheGuardedOne() {
        assertTrue(
                shifted(ZoneId.of("Asia/Kolkata")).length()
                        < shifted(ZoneId.of("America/New_York")).length() / 2);
    }
}
