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
package ai.koryki.sqlite.iql;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.sqlite.northwind.NorthwindSqlite;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/**
 * SQLite ships no time-zone database, so it cannot read a timestamp in any zone but UTC, and it
 * says so when the renderer or the database is built, not with a wrong day in the middle of a query
 * (docs/TEMPORAL.md, "The current time").
 */
class ModelZoneSqliteTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    @Test
    void aRendererForUtcIsAccepted() {
        assertDoesNotThrow(() -> new SqlQueryRenderer(SqliteDialect.INSTANCE, UTC));
        assertDoesNotThrow(() -> new SqlQueryRenderer(SqliteDialect.INSTANCE, ZoneId.of("Z")));
    }

    @Test
    void aRendererForAnotherZoneIsRefused() {
        KorykiaiException e =
                assertThrows(
                        KorykiaiException.class,
                        () -> new SqlQueryRenderer(SqliteDialect.INSTANCE, BERLIN));
        assertTrue(e.getMessage().contains("model zone must be UTC"), e.getMessage());
        assertTrue(e.getMessage().contains("Europe/Berlin"), e.getMessage());
    }

    @Test
    void aDatabaseForAnotherZoneIsRefused() {
        KorykiaiException e =
                assertThrows(KorykiaiException.class, () -> NorthwindSqlite.northwind(BERLIN));
        assertTrue(e.getMessage().contains("model zone must be UTC"), e.getMessage());
    }

    @Test
    void aDatabaseForUtcIsAccepted() {
        assertDoesNotThrow(() -> NorthwindSqlite.northwind(UTC).close());
    }
}
