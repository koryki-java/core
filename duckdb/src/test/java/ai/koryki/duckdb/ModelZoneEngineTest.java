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
package ai.koryki.duckdb;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.databases.cases.ListWithSqlResult;
import ai.koryki.databases.cases.StableFormat;
import ai.koryki.databases.northwind.duckdb.NorthwindDuckdb;
import ai.koryki.databases.temporal.duckdb.TemporalService;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.HeaderInfo;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The model zone is one setting given twice, to the database session and to the renderer; an engine
 * built from two different zones is refused when it is built (docs/TEMPORAL.md, "Time zones"). And
 * the arithmetic on a point-in-time column that the model-zone contract does not cover.
 */
class ModelZoneEngineTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId EAST = ZoneId.of("Pacific/Kiritimati");
    private static final ZoneId WEST = ZoneId.of("Pacific/Pago_Pago");

    private static EngineBuilder<HeaderInfo, ListWithSqlResult<HeaderInfo>> builder(
            ZoneId database, ZoneId renderer) {
        return EngineBuilder.headers(
                NorthwindDuckdb.<ListWithSqlResult<HeaderInfo>>northwind(database),
                TemporalService.resolver(),
                () -> new SqlQueryRenderer(renderer));
    }

    @Test
    void aDatabaseAndARendererInDifferentZonesAreRefused() {
        KorykiaiException e =
                assertThrows(KorykiaiException.class, () -> builder(NEW_YORK, UTC).build());
        assertTrue(e.getMessage().contains("America/New_York"), e.getMessage());
        assertTrue(e.getMessage().contains("UTC"), e.getMessage());
        assertTrue(e.getMessage().contains("same zone"), e.getMessage());
    }

    @Test
    void theSameZoneUnderTwoNamesIsAccepted() {
        assertDoesNotThrow(() -> builder(UTC, ZoneOffset.UTC).build());
        assertDoesNotThrow(() -> builder(NEW_YORK, NEW_YORK).build());
    }

    private static Object cell(ZoneId zone, String kql) throws java.io.IOException {
        Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> engine =
                builder(zone, zone).valueFormat(new StableFormat(Locale.ROOT)).build();
        return engine.executeKQL(kql, ListWithSqlResult::new).getRows().get(0).get(0);
    }

    private static LocalDateTime wallClock(Object value) {
        if (value instanceof LocalDateTime t) {
            return t;
        }
        String text = String.valueOf(value).replace(' ', 'T');
        if (text.endsWith("Z") || text.matches(".*[+-]\\d\\d:\\d\\d$")) {
            return OffsetDateTime.parse(text)
                    .withOffsetSameInstant(ZoneOffset.UTC)
                    .toLocalDateTime();
        }
        return LocalDateTime.parse(text);
    }

    /**
     * An EPOCH column plus a duration is a calendar operation: it is done on the wall-clock in the
     * model zone, and the result is that wall-clock, not an epoch again.
     */
    @Test
    void anEpochPlusADurationIsAWallClockInTheModelZone() throws java.io.IOException {
        String nr1 = "FIND check_temporal c FILTER c.nr = 1 FETCH ";
        for (ZoneId zone : new ZoneId[] {UTC, EAST, WEST}) {
            LocalDateTime shown = wallClock(cell(zone, nr1 + "c.timestamp_unix_epoche"));
            assertEquals(
                    shown.plusDays(1),
                    wallClock(cell(zone, nr1 + "c.timestamp_unix_epoche + 1d")),
                    "epoch + 1d in " + zone);
        }
    }
}
