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
package ai.koryki.databases.cases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.kql.Engine;
import ai.koryki.kql.HeaderInfo;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * A non-UTC model zone, end to end on one engine: what "which day, week or hour does this row fall
 * in" and "what is today" mean when the model zone is not UTC (docs/TEMPORAL.md, "Time zones" and
 * "The current time"). The same rows and the same answers on every engine, so a dialect that gets a
 * zone wrong shows here. A dialect test extends this and says how to reach its database, over the
 * bed {@code check_temporal}.
 *
 * <p>The zone pair is the one that needs no pinned clock: Pacific/Kiritimati (UTC+14) and
 * Pacific/Pago_Pago (UTC-11) are 25 hours apart, so at any moment they are on different dates. An
 * engine that ignores the model zone therefore fails for one of them whatever time of day the test
 * runs and whatever zone the machine is in. A run that crosses midnight in a zone is accepted on
 * either side of it.
 *
 * <p>The rules the cases pin: a DATE or TIME is never converted between zones; an INSTANT or EPOCH
 * column is a point in time, shown, compared and bucketed in the model zone; a column declared
 * {@code TIMESTAMP_WALLCLOCK:zone} is converted from that zone; a literal and now() are wall-clocks
 * of the model zone; today() is the date there.
 */
public abstract class ModelZoneContract {

    protected static final ZoneId UTC = ZoneId.of("UTC");
    protected static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    protected static final ZoneId EAST = ZoneId.of("Pacific/Kiritimati");
    protected static final ZoneId WEST = ZoneId.of("Pacific/Pago_Pago");
    protected static final List<ZoneId> ZONES = List.of(UTC, NEW_YORK, EAST, WEST);

    /** check_temporal nr 1, {@code timestamp_zoned}, an INSTANT. */
    protected static final Instant NR1 = Instant.parse("2024-04-12T12:14:40Z");

    /** check_temporal nr 1, {@code ts_new_york}, stored as a New York wall-clock. */
    protected static final LocalDateTime NR1_NEW_YORK_WALLCLOCK =
            LocalDateTime.of(2024, 3, 15, 14, 30, 50);

    protected static final String NR1_ONLY = "FIND check_temporal c FILTER c.nr = 1 FETCH ";

    private final Map<ZoneId, Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>>> engines =
            new HashMap<>();

    /**
     * The engine of this dialect over the catalog of {@code check_temporal}, with {@code zone} both
     * as the zone of the database session and as the zone of the renderer.
     */
    protected abstract Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> newEngine(ZoneId zone);

    private synchronized Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> engine(ZoneId zone) {
        return engines.computeIfAbsent(zone, this::newEngine);
    }

    /**
     * A case that reads an INSTANT column calls this first. A bed may hold such a column in a type
     * that has already lost the instant (Trino over a connector that exposes a naive timestamp);
     * its test then skips here, with the reason, and nothing is claimed for it. Default: the column
     * keeps its instant.
     */
    protected void assumeInstantColumnsKeepTheirInstant() {}

    /**
     * A case that reads a naive or wall-clock column calls this first. A bed may declare such a
     * column in a type that shifts with the session zone (a MariaDB {@code TIMESTAMP}, where a
     * wall-clock belongs in a {@code DATETIME}); its test then skips here, with the reason.
     * Default: the column holds a wall-clock.
     */
    protected void assumeNaiveColumnsAreWallClocks() {}

    protected final List<List<Object>> rows(ZoneId zone, String kql) throws IOException {
        return engine(zone).executeKQL(kql, ListWithSqlResult::new).getRows();
    }

    protected final Object cell(ZoneId zone, String kql) throws IOException {
        return rows(zone, kql).get(0).get(0);
    }

    // ------------------------------------------------------------------ reading values

    /**
     * The wall-clock a value shows, whatever type the driver hands it in. A value that wrongly
     * arrives as an offset timestamp is reduced to its UTC wall-clock, so a wrong instant shows up
     * as a wrong number and not as a parse error.
     */
    protected static LocalDateTime wallClock(Object value) {
        if (value instanceof LocalDateTime t) {
            return t;
        }
        if (value instanceof java.sql.Timestamp t) {
            return t.toLocalDateTime();
        }
        if (value instanceof OffsetDateTime t) {
            return t.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }
        if (value instanceof Instant t) {
            return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
        }
        String text = String.valueOf(value).trim().replace(' ', 'T');
        if (text.endsWith("Z") || text.matches(".*[+-]\\d\\d:\\d\\d$")) {
            return OffsetDateTime.parse(text)
                    .withOffsetSameInstant(ZoneOffset.UTC)
                    .toLocalDateTime();
        }
        return LocalDateTime.parse(text);
    }

    /** The calendar day a value shows. */
    protected static LocalDate day(Object value) {
        if (value instanceof LocalDate d) {
            return d;
        }
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        if (value instanceof LocalDateTime t) {
            return t.toLocalDate();
        }
        if (value instanceof java.sql.Timestamp t) {
            return t.toLocalDateTime().toLocalDate();
        }
        return LocalDate.parse(String.valueOf(value).trim().substring(0, 10));
    }

    protected static int whole(Object value) {
        return new BigDecimal(String.valueOf(value)).intValue();
    }

    // ------------------------------------------------------------------ today

    /** today() is the date in the model zone. */
    @Test
    public void todayIsTheDateInTheModelZone() throws IOException {
        LocalDate east = today(EAST);
        LocalDate west = today(WEST);
        assertNotEquals(east, west, "25 hours apart: the two zones are never on the same date");
    }

    private LocalDate today(ZoneId zone) throws IOException {
        LocalDate before = LocalDate.now(zone);
        LocalDate got = day(cell(zone, NR1_ONLY + "today() d"));
        LocalDate after = LocalDate.now(zone);
        assertTrue(
                got.equals(before) || got.equals(after),
                "today() in " + zone + " was " + got + ", the clock there said " + before);
        return got;
    }

    /** now() is a TIMESTAMP, a wall-clock in the model zone. */
    @Test
    public void nowIsAWallClockInTheModelZone() throws IOException {
        for (ZoneId zone : List.of(EAST, WEST)) {
            LocalDateTime got = wallClock(cell(zone, NR1_ONLY + "now() n"));
            long off = Math.abs(Duration.between(got, LocalDateTime.now(zone)).getSeconds());
            assertTrue(off < 300, "now() in " + zone + " was " + got);
        }
    }

    // ------------------------------------------------------------------ instants

    /** The day and the hour an instant falls in are those of the model zone. */
    @Test
    public void anInstantIsBucketedInTheModelZone() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : ZONES) {
            List<Object> row =
                    rows(zone, NR1_ONLY + "to_date(c.timestamp_zoned) d, hour(c.timestamp_zoned) h")
                            .get(0);
            LocalDateTime expected = NR1.atZone(zone).toLocalDateTime();
            assertEquals(expected.toLocalDate(), day(row.get(0)), "day in " + zone);
            assertEquals(expected.getHour(), whole(row.get(1)), "hour in " + zone);
        }
    }

    /** A literal is a model-zone wall-clock, so it names a different instant per zone. */
    @Test
    public void aTimestampLiteralIsReadInTheModelZone() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        LocalDateTime literal = LocalDateTime.of(2024, 4, 13, 0, 0, 0);
        for (ZoneId zone : ZONES) {
            Set<String> nrs =
                    rows(
                                    zone,
                                    "FIND check_temporal c FILTER c.timestamp_zoned >= \"2024-04-13 00:00:00\" FETCH c.nr")
                            .stream()
                            .map(r -> String.valueOf(whole(r.get(0))))
                            .collect(Collectors.toSet());
            boolean nr1After = !NR1.isBefore(literal.atZone(zone).toInstant());
            assertEquals(nr1After, nrs.contains("1"), "nr 1 against the literal in " + zone);
        }
    }

    /** An instant plus a duration is a wall-clock in the model zone, not an instant again. */
    @Test
    public void anInstantPlusADurationIsAWallClockInTheModelZone() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : List.of(EAST, WEST)) {
            assertEquals(
                    NR1.plusSeconds(3600).atZone(zone).toLocalDateTime(),
                    wallClock(cell(zone, NR1_ONLY + "c.timestamp_zoned + 1h")),
                    "instant + 1h in " + zone);
        }
    }

    /** The first of the month an instant falls in is read in the model zone. */
    @Test
    public void aCalendarFunctionOfAnInstantIsAWallClockInTheModelZone() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : List.of(EAST, WEST)) {
            LocalDate first = NR1.atZone(zone).toLocalDate().withDayOfMonth(1);
            assertEquals(
                    first,
                    day(cell(zone, NR1_ONLY + "month_begin(c.timestamp_zoned) m")),
                    "month_begin in " + zone);
        }
    }

    /** An EPOCH column is a point in time like an INSTANT, so its day and hour are the zone's. */
    @Test
    public void anEpochColumnIsBucketedInTheModelZone() throws IOException {
        for (ZoneId zone : List.of(EAST, WEST)) {
            LocalDateTime shown = wallClock(cell(zone, NR1_ONLY + "c.timestamp_unix_epoche"));
            List<Object> row =
                    rows(
                                    zone,
                                    NR1_ONLY
                                            + "to_date(c.timestamp_unix_epoche) d,"
                                            + " hour(c.timestamp_unix_epoche) h")
                            .get(0);
            assertEquals(shown.toLocalDate(), day(row.get(0)), "day in " + zone);
            assertEquals(shown.getHour(), whole(row.get(1)), "hour in " + zone);
        }
    }

    // ------------------------------------------------------------------ declared zones

    /** A wall-clock(zone) column is converted from its declared zone into the model zone. */
    @Test
    public void aDeclaredZoneWallClockIsConvertedIntoTheModelZone() throws IOException {
        assumeNaiveColumnsAreWallClocks();
        for (ZoneId zone : ZONES) {
            LocalDateTime expected =
                    NR1_NEW_YORK_WALLCLOCK
                            .atZone(NEW_YORK)
                            .withZoneSameInstant(zone)
                            .toLocalDateTime();
            assertEquals(expected, wallClock(cell(zone, NR1_ONLY + "c.ts_new_york")), "in " + zone);
        }
    }

    /**
     * A DATE is a calendar day and has no instant: it is shown as stored, whatever the model zone.
     * {@code date_new_york} once carried a declared zone and was converted; it is a plain DATE now.
     */
    @Test
    public void aDateIsNeverConverted() throws IOException {
        for (String column : List.of("c.date_new_york", "c.date_date")) {
            LocalDate stored = day(cell(UTC, NR1_ONLY + column));
            for (ZoneId zone : ZONES) {
                assertEquals(stored, day(cell(zone, NR1_ONLY + column)), column + " in " + zone);
            }
        }
    }

    // ------------------------------------------------------------------ explicit crossings

    /** at_zone / to_utc on a naive column, which the model-zone wall-clock rule covers. */
    @Test
    public void explicitZoneCrossingOfANaiveColumnHonoursTheModelZone() throws IOException {
        assumeNaiveColumnsAreWallClocks();
        LocalDateTime base = LocalDateTime.of(2024, 6, 1, 9, 0, 0); // ts_diff_base, nr 1
        for (ZoneId zone : ZONES) {
            // base is a wall-clock in the model zone; at_zone gives the same instant's UTC
            // wall-clock
            assertEquals(
                    base.atZone(zone).withZoneSameInstant(UTC).toLocalDateTime(),
                    wallClock(cell(zone, NR1_ONLY + "at_zone(c.ts_diff_base, 'UTC')")),
                    "at_zone in " + zone);
            // to_utc: base is a UTC wall-clock, the result is that instant's wall-clock in the
            // model zone
            assertEquals(
                    base.atZone(UTC).withZoneSameInstant(zone).toLocalDateTime(),
                    wallClock(cell(zone, NR1_ONLY + "to_utc(c.ts_diff_base, 'UTC')")),
                    "to_utc in " + zone);
        }
    }

    /** at_zone() of an INSTANT column: the instant is a wall-clock of the model zone first. */
    @Test
    public void atZoneOfAnInstantColumn() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : List.of(NEW_YORK, EAST, WEST)) {
            assertEquals(
                    NR1.atZone(UTC).toLocalDateTime(),
                    wallClock(cell(zone, NR1_ONLY + "at_zone(c.timestamp_zoned, 'UTC')")),
                    "at_zone(instant, 'UTC') in " + zone);
        }
    }

    /** The day an instant falls on in another zone, the documented use of at_zone(). */
    @Test
    public void theDayInAnotherZoneOfAnInstant() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : List.of(EAST, WEST)) {
            Object day =
                    cell(zone, NR1_ONLY + "to_date(at_zone(c.timestamp_zoned, 'Europe/Berlin')) d");
            assertEquals(
                    NR1.atZone(ZoneId.of("Europe/Berlin")).toLocalDate(),
                    day(day),
                    "the order day in Berlin, model zone " + zone);
        }
    }

    /**
     * at_zone() of an expression: the value is parenthesised, AT TIME ZONE binds tighter than +.
     */
    @Test
    public void atZoneOfACompoundExpression() throws IOException {
        assertEquals(
                LocalDateTime.of(2024, 6, 1, 19, 0, 0),
                wallClock(cell(UTC, NR1_ONLY + "at_zone(c.ts_diff_base + 10h, 'UTC')")));
    }
}
