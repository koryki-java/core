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
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.junit.jupiter.api.TestInstance;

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
 * either side of it. The current time is checked against the database's own clock, never this JVM's
 * (see {@link #databaseNow}).
 *
 * <p>The rules the cases pin: a DATE or TIME is never converted between zones; an INSTANT or EPOCH
 * column is a point in time, shown, compared and bucketed in the model zone; a column declared
 * {@code TIMESTAMP_WALLCLOCK:zone} is converted from that zone; a literal and now() are wall-clocks
 * of the model zone; today() is the date there.
 *
 * <p>One instance for all cases of a class: the engines, one per zone and each holding a database
 * connection, are kept in a field. With an instance for every case each of the 29 cases opened
 * connections of its own and never closed them, and the Oracle container (200 processes) ran out of
 * them in a full run of the module (ORA-00020, ORA-17800 in the next class to connect).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class ModelZoneContract {

    protected static final ZoneId UTC = ZoneId.of("UTC");
    protected static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    protected static final ZoneId EAST = ZoneId.of("Pacific/Kiritimati");
    protected static final ZoneId WEST = ZoneId.of("Pacific/Pago_Pago");
    protected static final List<ZoneId> ZONES = List.of(UTC, NEW_YORK, EAST, WEST);

    /** check_temporal nr 1, {@code timestamp_zoned}, an INSTANT. */
    protected static final Instant NR1 = Instant.parse("2024-04-12T12:14:40Z");

    /**
     * check_temporal nr 2, a winter instant ({@code timestamp_zoned}, and the same in epoch form).
     */
    protected static final Instant NR2 = Instant.parse("2025-12-31T23:59:59Z");

    /**
     * check_temporal nr 3 and nr 4: the night New York turned its clocks back on 2024-11-03. The
     * wall-clock 01:30 occurs twice there, so {@code ts_new_york} holds it for both rows, and
     * {@code timestamp_zoned} holds the two instants it stands for, 05:30Z (EDT) and 06:30Z (EST).
     */
    protected static final LocalDateTime REPEATED_HOUR = LocalDateTime.of(2024, 11, 3, 1, 30, 0);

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

    protected final ListWithSqlResult<HeaderInfo> result(ZoneId zone, String kql)
            throws IOException {
        return engine(zone).executeKQL(kql, ListWithSqlResult::new);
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

    /** The seconds a duration shows, whether it arrives as a Duration, a number or ISO text. */
    protected static long seconds(Object value) {
        if (value instanceof Duration d) {
            return d.getSeconds();
        }
        if (value instanceof Number n) {
            return n.longValue();
        }
        return Duration.parse(String.valueOf(value).trim()).getSeconds();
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
        LocalDate before = databaseNow(zone).toLocalDate();
        LocalDate got = day(cell(zone, NR1_ONLY + "today() d"));
        LocalDate after = databaseNow(zone).toLocalDate();
        assertTrue(
                got.equals(before) || got.equals(after),
                "today() in " + zone + " was " + got + ", the database clock there said " + before);
        return got;
    }

    /** now() is a TIMESTAMP, a wall-clock in the model zone. */
    @Test
    public void nowIsAWallClockInTheModelZone() throws IOException {
        for (ZoneId zone : List.of(EAST, WEST)) {
            LocalDateTime expected = databaseNow(zone);
            LocalDateTime got = wallClock(cell(zone, NR1_ONLY + "now() n"));
            long off = Math.abs(Duration.between(got, expected).getSeconds());
            assertTrue(
                    off < 300,
                    "now() in "
                            + zone
                            + " was "
                            + got
                            + ", the database clock there said "
                            + expected);
        }
    }

    /**
     * The database's own clock as a wall-clock in {@code zone}: now() read with model zone UTC,
     * converted here. The reference is the database and not this JVM, because the two need not
     * agree: a database in a VM or on another host may run minutes or hours apart (a podman VM that
     * slept with the laptop was an hour behind), and a test that compared with the JVM went red for
     * a clock and not for a zone. An engine that ignores the model zone still fails, since
     * Pacific/Kiritimati and Pacific/Pago_Pago are 14 and -11 hours from the UTC reading.
     */
    protected final LocalDateTime databaseNow(ZoneId zone) throws IOException {
        LocalDateTime utc = wallClock(cell(UTC, NR1_ONLY + "now() n"));
        return utc.atZone(UTC).withZoneSameInstant(zone).toLocalDateTime();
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

    // ------------------------------------------------------------------ winter, and a repeated
    // hour

    /**
     * A winter instant is read with the winter offset: New York is on standard time in December,
     * four weeks after the April row every other case uses.
     */
    @Test
    public void aWinterInstantIsBucketedInTheModelZone() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : ZONES) {
            LocalDateTime expected = NR2.atZone(zone).toLocalDateTime();
            List<Object> row =
                    rows(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr = 2"
                                            + " FETCH to_date(c.timestamp_zoned) d,"
                                            + " hour(c.timestamp_zoned) h,"
                                            + " to_date(c.timestamp_unix_epoche) de,"
                                            + " hour(c.timestamp_unix_epoche) he")
                            .get(0);
            assertEquals(expected.toLocalDate(), day(row.get(0)), "instant day in " + zone);
            assertEquals(expected.getHour(), whole(row.get(1)), "instant hour in " + zone);
            assertEquals(expected.toLocalDate(), day(row.get(2)), "epoch day in " + zone);
            assertEquals(expected.getHour(), whole(row.get(3)), "epoch hour in " + zone);
        }
    }

    /**
     * The two instants of the repeated hour are an hour apart and show the same wall-clock in the
     * zone that repeats it: that is what a wall-clock reading is. Their difference is the subject
     * of {@link #aDifferenceOfTwoInstantsIsTheTimeThatElapsed}.
     */
    @Test
    public void theTwoInstantsOfARepeatedHourShowTheSameHour() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (int nr : new int[] {3, 4}) {
            List<Object> row =
                    rows(
                                    NEW_YORK,
                                    "FIND check_temporal c FILTER c.nr = "
                                            + nr
                                            + " FETCH to_date(c.timestamp_zoned) d,"
                                            + " hour(c.timestamp_zoned) h")
                            .get(0);
            assertEquals(REPEATED_HOUR.toLocalDate(), day(row.get(0)), "day of nr " + nr);
            assertEquals(1, whole(row.get(1)), "hour of nr " + nr);
        }
    }

    /**
     * A wall-clock(zone) value in the hour that its zone repeats is read as its first occurrence,
     * the daylight-saving side, on every engine; engines on their own disagree (DuckDB, PostgreSQL
     * and Oracle take the later, MariaDB the earlier). In the zone that repeats it, the value is
     * the model-zone wall-clock already and is not converted at all.
     */
    @Test
    public void aRepeatedHourOfADeclaredWallClockIsItsFirstOccurrence() throws IOException {
        assumeNaiveColumnsAreWallClocks();
        for (int nr : new int[] {3, 4}) {
            for (ZoneId zone : ZONES) {
                LocalDateTime expected =
                        REPEATED_HOUR
                                .atZone(NEW_YORK)
                                .withEarlierOffsetAtOverlap()
                                .withZoneSameInstant(zone)
                                .toLocalDateTime();
                assertEquals(
                        expected,
                        wallClock(
                                cell(
                                        zone,
                                        "FIND check_temporal c FILTER c.nr = "
                                                + nr
                                                + " FETCH c.ts_new_york")),
                        "ts_new_york of nr " + nr + " in " + zone);
            }
        }
    }

    /**
     * The repeated stretch of any zone is read as its first occurrence, whatever its length and
     * wherever it falls: an hour in New York, Berlin, Dublin and Sydney (April, southern
     * hemisphere), half an hour on Lord Howe Island. Engines pick the later occurrence or the
     * earlier one by themselves, and differ on Lord Howe too.
     */
    @Test
    public void aRepeatedStretchIsItsFirstOccurrenceInEveryZone() throws IOException {
        String[][] cases = {
            {"America/New_York", "2024-11-03T01:30:00"},
            {"Europe/Berlin", "2024-10-27T02:30:00"},
            {"Europe/Dublin", "2024-10-27T01:30:00"},
            {"Australia/Sydney", "2024-04-07T02:30:00"},
            {"Australia/Lord_Howe", "2024-04-07T01:45:00"},
            {"Australia/Lord_Howe", "2024-04-07T01:15:00"}, // once only: before the repeat
            {"Asia/Kolkata", "2024-07-01T12:00:00"}, // no daylight saving time at all
        };
        for (String[] c : cases) {
            LocalDateTime wall = LocalDateTime.parse(c[1]);
            LocalDateTime expected =
                    wall.atZone(ZoneId.of(c[0]))
                            .withEarlierOffsetAtOverlap()
                            .withZoneSameInstant(UTC)
                            .toLocalDateTime();
            assertEquals(
                    expected,
                    wallClock(
                            cell(
                                    UTC,
                                    "FIND check_temporal c FILTER c.nr = 1 FETCH to_utc(\""
                                            + c[1].replace('T', ' ')
                                            + "\", '"
                                            + c[0]
                                            + "') x")),
                    c[1] + " in " + c[0]);
        }
    }

    /**
     * A wall-clock in the stretch a zone skips when its clocks go forward is no instant. It is read
     * as {@code java.time} reads it: shifted forward by the length of the skip, so 02:30 on the
     * night New York goes from 02:00 to 03:00 is 03:30 daylight time. Engines on their own do three
     * different things (shift it, move it to the instant of the change, refuse it).
     */
    @Test
    public void aSkippedStretchIsShiftedForwardInEveryZone() throws IOException {
        String[][] cases = {
            {"America/New_York", "2024-03-10T02:30:00"},
            {"Europe/Berlin", "2024-03-31T02:30:00"},
            {"Australia/Sydney", "2024-10-06T02:30:00"},
            {"Australia/Lord_Howe", "2024-10-06T02:15:00"}, // a 30 minute skip
            {"America/New_York", "2024-03-10T01:59:00"}, // just before the skip: unchanged
            {"America/New_York", "2024-03-10T03:00:00"}, // just after it: unchanged
        };
        for (String[] c : cases) {
            LocalDateTime wall = LocalDateTime.parse(c[1]);
            LocalDateTime expected =
                    wall.atZone(ZoneId.of(c[0])).withZoneSameInstant(UTC).toLocalDateTime();
            assertEquals(
                    expected,
                    wallClock(
                            cell(
                                    UTC,
                                    "FIND check_temporal c FILTER c.nr = 1 FETCH to_utc(\""
                                            + c[1].replace('T', ' ')
                                            + "\", '"
                                            + c[0]
                                            + "') x")),
                    c[1] + " in " + c[0]);
        }
    }

    /**
     * A DATE given to a zone function is the wall-clock at its midnight, as in a comparison with a
     * timestamp, and is not converted by being a date. Engines read a bare date differently: on
     * PostgreSQL it is a {@code timestamptz} in the session zone first, which makes {@code to_utc}
     * the other direction.
     */
    @Test
    public void aDateGivenToAZoneFunctionIsItsMidnight() throws IOException {
        LocalDateTime midnight = LocalDateTime.of(2024, 4, 12, 0, 0, 0); // date_date, nr 1
        ZoneId newYork = NEW_YORK;
        for (ZoneId zone : ZONES) {
            assertEquals(
                    midnight.atZone(newYork).withZoneSameInstant(zone).toLocalDateTime(),
                    wallClock(
                            cell(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr = 1"
                                            + " FETCH to_utc(c.date_date, 'America/New_York') x")),
                    "to_utc of a date, model zone " + zone);
            assertEquals(
                    midnight.atZone(zone).withZoneSameInstant(newYork).toLocalDateTime(),
                    wallClock(
                            cell(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr = 1"
                                            + " FETCH at_zone(c.date_date, 'America/New_York') x")),
                    "at_zone of a date, model zone " + zone);
        }
    }

    /**
     * A zone that never changes its clocks has neither a repeated nor a skipped stretch, so the
     * plain conversion is exact and no {@code CASE} is written: the statement stays as short as the
     * engine's own conversion. The zone that matters is the one the value is read in, the named
     * zone for {@code to_utc} and the model zone for {@code at_zone}.
     */
    @Test
    public void aZoneWithoutDaylightSavingTimeUsesTheShortConversion() throws IOException {
        LocalDateTime base = LocalDateTime.of(2024, 6, 1, 9, 0, 0); // ts_diff_base, nr 1
        for (String named : new String[] {"Asia/Kolkata", "Asia/Tokyo"}) {
            ZoneId zone = ZoneId.of(named);
            for (ZoneId model : ZONES) {
                ListWithSqlResult<HeaderInfo> r =
                        result(model, NR1_ONLY + "to_utc(c.ts_diff_base, '" + named + "') x");
                assertEquals(
                        base.atZone(zone).withZoneSameInstant(model).toLocalDateTime(),
                        wallClock(r.getRows().get(0).get(0)),
                        "to_utc from " + named + ", model zone " + model);
                assertFalse(
                        r.getSql().toUpperCase().contains("CASE"),
                        "to_utc from " + named + " needs no CASE:\n" + r.getSql());
            }
            for (ZoneId model : ZONES) {
                ListWithSqlResult<HeaderInfo> r =
                        result(model, NR1_ONLY + "at_zone(c.ts_diff_base, '" + named + "') x");
                assertEquals(
                        base.atZone(model).withZoneSameInstant(zone).toLocalDateTime(),
                        wallClock(r.getRows().get(0).get(0)),
                        "at_zone to " + named + ", model zone " + model);
                // the value is read in the model zone: only a zone with daylight saving time
                // needs the repeated and the skipped stretch looked at
                assertEquals(
                        NEW_YORK.equals(model),
                        r.getSql().toUpperCase().contains("CASE"),
                        "at_zone in model zone " + model + ":\n" + r.getSql());
            }
        }
    }

    // ------------------------------------------------------------------ differences

    /**
     * Two points in time differ by the time that elapsed between them, in every model zone, across
     * a DST change too: read through a zone that observes DST, the two instants of the repeated
     * hour would differ by nothing, and a summer and a winter instant by an hour too little. A
     * wall-clock has no instant of its own, so a difference with one is a wall-clock difference,
     * below.
     */
    @Test
    public void aDifferenceOfTwoInstantsIsTheTimeThatElapsed() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : ZONES) {
            assertEquals(
                    3600,
                    seconds(
                            cell(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr >= 3"
                                            + " FETCH max(c.timestamp_zoned)"
                                            + " - min(c.timestamp_zoned) d")),
                    "the repeated hour, in " + zone);
            assertEquals(
                    Duration.between(NR1, NR2).getSeconds(),
                    seconds(
                            cell(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr <= 2"
                                            + " FETCH max(c.timestamp_zoned)"
                                            + " - min(c.timestamp_zoned) d")),
                    "April to December, in " + zone);
        }
    }

    /** The same for an EPOCH column, and for an instant against an epoch of the same moment. */
    @Test
    public void aDifferenceOfTwoEpochValuesIsTheTimeThatElapsed() throws IOException {
        for (ZoneId zone : ZONES) {
            assertEquals(
                    Duration.between(NR1, NR2).getSeconds(),
                    seconds(
                            cell(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr <= 2"
                                            + " FETCH max(c.timestamp_unix_epoche)"
                                            + " - min(c.timestamp_unix_epoche) d")),
                    "epoch seconds, April to December, in " + zone);
            assertEquals(
                    Duration.between(NR1, NR2).getSeconds(),
                    seconds(
                            cell(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr <= 2"
                                            + " FETCH max(c.timestamp_java_epoche)"
                                            + " - min(c.timestamp_java_epoche) d")),
                    "epoch millis, April to December, in " + zone);
        }
    }

    /** An instant and the epoch count of the same moment are the same point in time. */
    @Test
    public void anInstantAndItsEpochAreZeroApart() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : ZONES) {
            assertEquals(
                    0,
                    seconds(cell(zone, NR1_ONLY + "c.timestamp_zoned - c.timestamp_unix_epoche d")),
                    "in " + zone);
        }
    }

    /**
     * An instant against a wall-clock is measured on the wall-clock: the instant is read in the
     * model zone first, so both are on one clock.
     */
    @Test
    public void aDifferenceOfAnInstantAndAWallClockIsAWallClockDifference() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        assumeNaiveColumnsAreWallClocks();
        LocalDateTime base = LocalDateTime.of(2024, 6, 1, 9, 0, 0); // ts_diff_base, nr 1
        for (ZoneId zone : ZONES) {
            assertEquals(
                    Duration.between(base, NR1.atZone(zone).toLocalDateTime()).getSeconds(),
                    seconds(cell(zone, NR1_ONLY + "c.timestamp_zoned - c.ts_diff_base d")),
                    "in " + zone);
        }
    }

    // ------------------------------------------------------------------ points in time in
    // expressions

    /**
     * A point in time is read in the model zone wherever a function wants a date or a timestamp,
     * not only when the argument is the bare column: {@code hour(max(c.ts))} and {@code
     * hour(coalesce(c.ts, c.ts))} are the hour of that instant there. An engine without a session
     * zone would read it in the zone the value was stored with; an EPOCH count would not be a
     * timestamp at all.
     */
    @Test
    public void aPointInTimeInAnExpressionIsReadInTheModelZone() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : ZONES) {
            int nr1 = NR1.atZone(zone).getHour();
            int latest = NR2.atZone(zone).getHour();
            assertEquals(
                    nr1,
                    whole(
                            cell(
                                    zone,
                                    NR1_ONLY
                                            + "hour(coalesce(c.timestamp_zoned,"
                                            + " c.timestamp_zoned)) h")),
                    "hour(coalesce(instant)) in " + zone);
            assertEquals(
                    nr1,
                    whole(
                            cell(
                                    zone,
                                    NR1_ONLY
                                            + "hour(coalesce(c.timestamp_unix_epoche,"
                                            + " c.timestamp_unix_epoche)) h")),
                    "hour(coalesce(epoch)) in " + zone);
            assertEquals(
                    latest,
                    whole(cell(zone, "FIND check_temporal c FETCH hour(max(c.timestamp_zoned)) h")),
                    "hour(max(instant)) in " + zone);
            assertEquals(
                    latest,
                    whole(
                            cell(
                                    zone,
                                    "FIND check_temporal c"
                                            + " FETCH hour(max(c.timestamp_unix_epoche)) h")),
                    "hour(max(epoch)) in " + zone);
        }
    }

    // ------------------------------------------------------------------ comparisons

    /**
     * An EPOCH column against a timestamp literal: the literal is a model-zone wall-clock, so it
     * names a different count per zone. The INSTANT column of the same moment is the control.
     */
    @Test
    public void anEpochColumnIsComparedWithALiteralInTheModelZone() throws IOException {
        LocalDateTime literal = LocalDateTime.of(2024, 4, 13, 0, 0, 0);
        for (ZoneId zone : ZONES) {
            boolean nr1After = !NR1.isBefore(literal.atZone(zone).toInstant());
            for (String column : List.of("c.timestamp_unix_epoche", "c.timestamp_java_epoche")) {
                Set<String> nrs =
                        rows(
                                        zone,
                                        "FIND check_temporal c FILTER "
                                                + column
                                                + " >= \"2024-04-13 00:00:00\" FETCH c.nr")
                                .stream()
                                .map(r -> String.valueOf(whole(r.get(0))))
                                .collect(Collectors.toSet());
                assertEquals(nr1After, nrs.contains("1"), "nr 1, " + column + ", in " + zone);
            }
        }
    }

    /**
     * An INSTANT column against a wall-clock that is not a literal: a column of wall-clocks (here
     * {@code timestamp_timestamp}, the digits of the instant of nr 1 as a model-zone wall-clock),
     * from either side. A wall-clock names no instant until its zone is said, so the comparison is
     * the instant against the wall-clock's instant, which differs per zone; an engine without a
     * session zone reads the wall-clock as UTC and is right in UTC only.
     */
    @Test
    public void anInstantIsComparedWithAWallClockColumnInTheModelZone() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        assumeNaiveColumnsAreWallClocks();
        LocalDateTime digits = LocalDateTime.of(2024, 4, 12, 12, 14, 40);
        for (ZoneId zone : ZONES) {
            boolean instantNotBefore = !NR1.isBefore(digits.atZone(zone).toInstant());
            assertEquals(
                    instantNotBefore,
                    !rows(
                                    zone,
                                    NR1_ONLY.replace(
                                                    "FETCH ",
                                                    "AND c.timestamp_zoned >="
                                                            + " c.timestamp_timestamp FETCH ")
                                            + "c.nr")
                            .isEmpty(),
                    "instant >= wall-clock, in " + zone);
            assertEquals(
                    instantNotBefore,
                    !rows(
                                    zone,
                                    NR1_ONLY.replace(
                                                    "FETCH ",
                                                    "AND c.timestamp_timestamp <="
                                                            + " c.timestamp_zoned FETCH ")
                                            + "c.nr")
                            .isEmpty(),
                    "wall-clock <= instant, in " + zone);
        }
    }

    /**
     * An EPOCH count against a wall-clock column, from either side: the count is read in the model
     * zone, so both are wall-clocks on one clock. No engine does this by itself: three refuse to
     * compare a number with a timestamp, and MariaDB compares the digits and answers wrongly.
     */
    @Test
    public void anEpochIsComparedWithAWallClockColumnInTheModelZone() throws IOException {
        assumeNaiveColumnsAreWallClocks();
        LocalDateTime digits = LocalDateTime.of(2024, 4, 12, 12, 14, 40);
        for (ZoneId zone : ZONES) {
            boolean epochNotBefore = !NR1.isBefore(digits.atZone(zone).toInstant());
            for (String column : List.of("c.timestamp_unix_epoche", "c.timestamp_java_epoche")) {
                assertEquals(
                        epochNotBefore,
                        !rows(
                                        zone,
                                        "FIND check_temporal c FILTER c.nr = 1 AND "
                                                + column
                                                + " >= c.timestamp_timestamp FETCH c.nr")
                                .isEmpty(),
                        column + " >= wall-clock, in " + zone);
                assertEquals(
                        epochNotBefore,
                        !rows(
                                        zone,
                                        "FIND check_temporal c FILTER c.nr = 1 AND"
                                                + " c.timestamp_timestamp <= "
                                                + column
                                                + " FETCH c.nr")
                                .isEmpty(),
                        "wall-clock <= " + column + ", in " + zone);
            }
        }
    }

    // ------------------------------------------------------------------ nothing

    /** A row without a value gives no value, not an error: the all-null row nr 5. */
    @Test
    public void aMissingPointInTimeStaysMissing() throws IOException {
        assumeInstantColumnsKeepTheirInstant();
        for (ZoneId zone : List.of(UTC, NEW_YORK, EAST)) {
            List<Object> row =
                    rows(
                                    zone,
                                    "FIND check_temporal c FILTER c.nr = 5"
                                            + " FETCH to_date(c.timestamp_zoned) d,"
                                            + " hour(c.timestamp_zoned) h,"
                                            + " to_date(c.timestamp_unix_epoche) de,"
                                            + " c.timestamp_zoned - c.timestamp_unix_epoche x")
                            .get(0);
            for (Object cell : row) {
                assertTrue(cell == null, "nr 5 in " + zone + " gave " + cell);
            }
        }
    }
}
