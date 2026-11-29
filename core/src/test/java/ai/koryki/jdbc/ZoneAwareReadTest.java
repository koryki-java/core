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
package ai.koryki.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.catalog.types.CoreTypeEncoding;
import ai.koryki.catalog.types.CoreTypeFamily;
import ai.koryki.catalog.types.TypeDescriptor;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What the read boundary does with a point in time: which native column types it treats as
 * zone-aware, and how it turns what a driver hands over (an {@code OffsetDateTime}, a {@code
 * ZonedDateTime}, an {@code Instant}) into the model-zone wall-clock.
 *
 * <p>The type names are the ones the drivers report, measured or taken from their documentation,
 * not made up: a zone type that is missed here is read in the JVM's zone, which is the same query
 * printing different times on different machines.
 */
class ZoneAwareReadTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private static final Instant NR1 = Instant.parse("2024-04-12T12:14:40Z");
    private static final LocalDateTime NR1_NEW_YORK = LocalDateTime.of(2024, 4, 12, 8, 14, 40);

    /** SQL Server's JDBC type code for {@code datetimeoffset}; it is not in {@link Types}. */
    private static final int MSSQL_DATETIMEOFFSET = -155;

    /** Oracle's vendor codes for its two zone types. */
    private static final int ORACLE_TIMESTAMP_TZ = -101;

    private static final int ORACLE_TIMESTAMP_LTZ = -102;

    private final JdbcDatabase<?> database = new JdbcDatabase<>("test", null, UTC);

    private void zoneAware(boolean expected, int jdbcType, String typeName) {
        assertEquals(
                expected,
                database.isZoneAware(jdbcType, typeName),
                "JDBC type " + jdbcType + ", type name " + typeName);
    }

    @Test
    void theZoneTypesTheDriversReportAreZoneAware() {
        zoneAware(true, Types.TIMESTAMP, "timestamptz"); // pgjdbc reports it as a plain TIMESTAMP
        zoneAware(true, Types.TIMESTAMP_WITH_TIMEZONE, "TIMESTAMP WITH TIME ZONE"); // DuckDB
        zoneAware(true, Types.TIMESTAMP_WITH_TIMEZONE, null); // the code alone is enough
        zoneAware(true, ORACLE_TIMESTAMP_TZ, "TIMESTAMP WITH TIME ZONE");
        zoneAware(true, ORACLE_TIMESTAMP_TZ, "TIMESTAMP(6) WITH TIME ZONE");
        zoneAware(true, ORACLE_TIMESTAMP_LTZ, "TIMESTAMP WITH LOCAL TIME ZONE");
        zoneAware(true, MSSQL_DATETIMEOFFSET, "datetimeoffset");
        zoneAware(true, Types.TIMESTAMP, "TIMESTAMP_TZ"); // Snowflake, with the underscore
        zoneAware(true, Types.TIMESTAMP, "TIMESTAMP_LTZ");
        zoneAware(true, Types.TIMESTAMP, "TIMESTAMPTZ"); // and without
        zoneAware(true, Types.TIMESTAMP, "TIMESTAMPLTZ");
    }

    @Test
    void aWallClockTypeIsNotZoneAware() {
        zoneAware(false, Types.TIMESTAMP, "timestamp");
        zoneAware(false, Types.TIMESTAMP, "TIMESTAMP(6)");
        zoneAware(false, Types.TIMESTAMP, "timestamp without time zone");
        zoneAware(false, Types.TIMESTAMP, "TIMESTAMP_NTZ"); // Snowflake's wall-clock
        zoneAware(false, Types.TIMESTAMP, "datetime2"); // SQL Server's
        zoneAware(false, Types.TIMESTAMP, "DATETIME"); // MariaDB's, and what its TIMESTAMP shows as
        zoneAware(false, Types.TIMESTAMP, null);
        zoneAware(false, Types.VARCHAR, "TEXT"); // SQLite keeps a timestamp as text
        zoneAware(false, Types.DATE, "DATE");
    }

    // ---- the decoder ----------------------------------------------------------------------------

    private static Object decode(ZoneId zone, Object value, TypeDescriptor type) {
        return new CoreDecoder(zone)
                .decode(
                        value,
                        new ColumnInfo() {
                            @Override
                            public void setHeader(String header) {}

                            @Override
                            public TypeDescriptor getTypeDescriptor() {
                                return type;
                            }
                        });
    }

    private static final TypeDescriptor INSTANT =
            new TypeDescriptor("TIMESTAMPTZ", CoreTypeEncoding.INSTANT, CoreTypeFamily.TIMESTAMP);

    @Test
    void aPointInTimeIsShownInTheModelZoneWhateverTheDriverHandsOver() {
        for (TypeDescriptor type : List.of(TypeDescriptor.TIMESTAMP, INSTANT)) {
            assertEquals(
                    NR1_NEW_YORK,
                    decode(NEW_YORK, NR1, type),
                    "an Instant, as " + type.getPhysicalTypeName());
            assertEquals(
                    NR1_NEW_YORK,
                    decode(NEW_YORK, OffsetDateTime.ofInstant(NR1, ZoneOffset.ofHours(9)), type),
                    "an OffsetDateTime of another offset, as " + type.getPhysicalTypeName());
            assertEquals(
                    NR1_NEW_YORK,
                    decode(NEW_YORK, NR1.atZone(ZoneId.of("Asia/Tokyo")), type),
                    "a ZonedDateTime of another zone, as " + type.getPhysicalTypeName());
        }
    }

    @Test
    void aWallClockStaysWhatItIs() {
        LocalDateTime wallClock = LocalDateTime.of(2024, 4, 12, 12, 14, 40);
        assertEquals(wallClock, decode(NEW_YORK, wallClock, TypeDescriptor.TIMESTAMP));
        assertEquals(wallClock, decode(UTC, wallClock, TypeDescriptor.TIMESTAMP));
    }

    /** The same inside a container: an array of instants is an array of model-zone wall-clocks. */
    @Test
    void anInstantInsideAnArrayIsShownInTheModelZone() {
        java.sql.Array array =
                (java.sql.Array)
                        Proxy.newProxyInstance(
                                ZoneAwareReadTest.class.getClassLoader(),
                                new Class<?>[] {java.sql.Array.class},
                                (proxy, method, args) -> {
                                    if (method.getName().equals("getArray")) {
                                        return new Object[] {
                                            OffsetDateTime.ofInstant(NR1, ZoneOffset.UTC), null
                                        };
                                    }
                                    throw new SQLException("not needed: " + method.getName());
                                });
        Object decoded = decode(NEW_YORK, array, TypeDescriptor.array(INSTANT));

        assertTrue(decoded instanceof List<?>, String.valueOf(decoded));
        List<?> list = (List<?>) decoded;
        assertEquals(2, list.size());
        assertEquals(NR1_NEW_YORK, list.get(0));
        assertNull(list.get(1), "a missing element stays missing");
    }
}
