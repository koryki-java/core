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
package ai.koryki.catalog.types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;

/**
 * What a catalog may say about the storage of a time value (docs/TEMPORAL.md, "Catalogs"): the
 * encodings a column can carry are checked when the catalog is read, so a wrong spelling fails
 * there and not as shifted values in a query.
 */
class TemporalEncodingTest {

    @Test
    void anEpochCountsInSecondsMillisMicrosOrNanos() {
        assertEquals(ChronoUnit.SECONDS, EpochTypeEncoding.parse("EPOCH:SECONDS").getUnit());
        assertEquals(ChronoUnit.MILLIS, EpochTypeEncoding.parse("EPOCH:MILLIS").getUnit());
        assertEquals(ChronoUnit.MICROS, EpochTypeEncoding.parse("EPOCH:MICROS").getUnit());
        assertEquals(ChronoUnit.NANOS, EpochTypeEncoding.parse("EPOCH:NANOS").getUnit());
    }

    /** Any other unit was accepted and read as SECONDS, so a misspelling shifted every value. */
    @Test
    void anEpochInAnyOtherUnitIsRefused() {
        for (String name :
                new String[] {
                    "EPOCH:DAYS", "EPOCH:MINUTES", "EPOCH:HOURS", "EPOCH:SECOND", "EPOCH:millis"
                }) {
            IllegalArgumentException e =
                    assertThrows(
                            IllegalArgumentException.class, () -> EpochTypeEncoding.parse(name));
            assertTrue(
                    e.getMessage().contains("SECONDS, MILLIS, MICROS or NANOS"),
                    name + ": " + e.getMessage());
        }
        assertThrows(IllegalArgumentException.class, () -> new EpochTypeEncoding(ChronoUnit.DAYS));
        assertThrows(
                IllegalArgumentException.class,
                () -> TypeEncodingRegistry.ofNullable("EPOCH:DAYS"));
    }

    @Test
    void aTimestampWallClockNamesItsZone() {
        TypeEncoding encoding =
                TypeEncodingRegistry.ofNullable("TIMESTAMP_WALLCLOCK:America/New_York");
        WallClockEncoding wallClock = assertInstanceOf(WallClockEncoding.class, encoding);
        assertEquals(ZoneId.of("America/New_York"), wallClock.getZone());
        assertEquals(CoreTypeFamily.TIMESTAMP, wallClock.family());
    }

    /** A DATE is a calendar day: there is no zone to convert it from, so there is no encoding. */
    @Test
    void aDateWallClockIsNoLongerSupported() {
        assertTrue(WallClockEncoding.matches("DATE_WALLCLOCK:America/New_York"));
        for (java.util.function.Supplier<Object> parse :
                java.util.List.<java.util.function.Supplier<Object>>of(
                        () -> WallClockEncoding.parse("DATE_WALLCLOCK:America/New_York"),
                        () -> TypeEncodingRegistry.ofNullable("DATE_WALLCLOCK:Europe/Berlin"))) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, parse::get);
            assertTrue(
                    e.getMessage().contains("DATE_WALLCLOCK is no longer supported"),
                    e.getMessage());
            assertTrue(e.getMessage().contains("never converted"), e.getMessage());
        }
    }
}
