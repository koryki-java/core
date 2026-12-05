---
menuTitle: "Temporal Types"
parent: "REFERENCE"
order: 3
---

# Temporal Types

This document is **normative**: it defines what KQL promises about temporal
types, independent of any SQL dialect. Dialects implement these semantics;
where a dialect cannot, the function or operation is rejected at validation
time — never silently approximated.

The design goal is familiarity for non-SQL experts: arithmetic just works.

## Types

| KQL type    | meaning                                   | literal                |
|-------------|-------------------------------------------|------------------------|
| `DATE`      | calendar day, no time, no zone            | `"2024-01-31"`         |
| `TIME`      | time of day, no date, no zone             | `"14:30:00"`           |
| `TIMESTAMP` | calendar day + time of day, no zone       | `"2024-01-31 14:30:00"`|
| `DURATION`  | amount of time, as a list of components   | `2d4h`, `1y2mo15d`     |

None of these types carries a zone. Where a stored value was written, and which
zone a calendar question is answered in, are the business of the catalog and the
model zone (see *Time zones* and *Catalogs*); a `DATE` or a `TIME` is never
converted between zones.

`DURATION` is the user-facing name of the internal `INTERVAL` type family.
A duration is an ordered list of `(value, unit)` components and is **never
normalized across the calendar/clock boundary**: `1mo30d` stays one month
and thirty days; it is not 2 months and not 61 days.

Units fall into two classes:

* **calendar units** — `y` (year), `q` (quarter), `mo` (month), `d` (day):
  variable length
* **clock units** — `h` (hour), `m` (minute), `s` (second), `ms`: fixed length

The day is a **calendar** unit: a civil day is 23 or 25 hours across a
daylight-saving transition, so its length is not fixed. Treating it as calendar
yields one rule users can rely on everywhere:

> **Duration arithmetic never changes a smaller digit unexpectedly.**

`+ 1d` keeps the time of day, `+ 1mo` keeps the day of month (modulo the
end-of-month clamping below). 

## Result-type algebra

Arithmetic on temporal values is closed under the following table. Any
combination not listed is a **validation error** .

### Addition / subtraction

| left        | op | right       | result      | rule                                                                                                                                                                           |
|-------------|----|-------------|-------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `DATE`      | ±  | `DURATION`  | `DATE`      | if the duration is calendar-only (`d mo q y`)                                                                                                                                  |
| `DATE`      | ±  | `DURATION`  | `TIMESTAMP` | if the duration has any clock component (`h m s ms`)                                                                                                                           |
| `TIMESTAMP` | ±  | `DURATION`  | `TIMESTAMP` |                                                                                                                                                                                |
| `TIME`      | ±  | `DURATION`  | `TIME`      | wraps around midnight (mod 24h); duration must be clock units (`h m s ms`); `d` and calendar units are a validation error                                                      |
| `DATE`      | +  | `TIME`      | `TIMESTAMP` | composition: day + time of day                                                                                                                                                 |
| `DATE`      | −  | `DATE`      | `DURATION`  | signed, in whole days (see *Distances and Boundaries*)                                                                                                                         |
| `TIMESTAMP` | −  | `TIMESTAMP` | `DURATION`  | signed **elapsed span** in clock units (`h m s ms`), never calendar `d mo q y` — a 50-hour span is `50h`, not `2d2h`; exact elapsed time between two points in time (`INSTANT`, `EPOCH`) in every model zone, a model-zone wall-clock span when an operand is a wall-clock (see *Daylight saving time*); for the calendar breakdown use `calendar_distance` |
| `TIME`      | −  | `TIME`      | `DURATION`  | signed, in `h m s`; may be negative — it does **not** wrap                                                                                                                     |
| `DURATION`  | ±  | `DURATION`  | `DURATION`  | component-wise merge, no cross-class normalization                                                                                                                             |

These rows are not commutative: `DATE`, `TIMESTAMP`, and `TIME` always occupy the **anchor** position on the left, and `DURATION` shifts the value.

### Multiplication

| left       | op | right     | result     | rule                          |
|------------|----|-----------|------------|-------------------------------|
| `DURATION` | ×  | integer   | `DURATION` | component-wise                |

Division of durations and multiplication by non-integers are not defined
(validation error).

### Bare numbers

A bare number never combines with a temporal value: `order_date + 30` is a
validation error ("30 what?"), because the fix is effortless and unambiguous
in KQL: `order_date + 30d`.

### Comparisons (`=`, `<`, `BETWEEN`, …)

| left        | right       | rule                                                                                                                                                                                                                                                                |
|-------------|-------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `DATE`      | `DATE`      | calendar order                                                                                                                                                                                                                                                      |
| `DATE`      | `TIMESTAMP` | the `DATE` is promoted to midnight (`00:00:00`)                                                                                                                                                                                                                     |
| `TIMESTAMP` | `TIMESTAMP` | chronological order                                                                                                                                                                                                                                                 |
| `TIME`      | `TIME`      | clock order (`23:59` > `00:01`; no wrap awareness)                                                                                                                                                                                                                  |
| `DURATION`  | `DURATION`  | only if both reduce to the **same unit class**: both clock (`h m s ms`, as elapsed time), both days (`d`), or both months (`mo q y`). Cross-class (`1mo` vs `30d`, `1d` vs `25h`) or mixed durations (`1d2h`) have no anchor-independent order — a validation error |

The restriction above applies only to durations koryki itself controls — duration literals and numeric
`INTERVAL:<unit>` columns. A **native interval column** carries the database's own total order, which
koryki does not override: a comparison involving a native interval is left to the dialect and is
therefore **dialect-defined, not portable**. This is deliberate — a user who already relies on the
database's interval ordering should not find it silently rejected. See *DuckDB → INTERVAL* in the appendix.

`BETWEEN` with a **literal** upper bound that names a *day* is not a plain inclusive range — it is
rewritten to a half-open interval so the range covers that whole day. A DATE always names a day; a
TIMESTAMP does so only when its time is the end of the day. See *Unit boundaries: begin / end*
below for the rewrite and its caveats.

### NULL

All temporal operations propagate NULL like every other SQL expression:
any NULL operand yields NULL.

## Distances and Boundaries

**DATE - DATE** differences come out in **whole days** — the smallest calendar
unit — **never in months or years**:

    2023-03-01 - 2023-02-01  =  28d
    2024-03-01 - 2024-02-01  =  29d      (leap year)

The result is never `1mo`: a month has no fixed length, so `1mo` would name
two different amounts of time in these two lines. The day-*count* between two
calendar dates is exact and unambiguous — a day's variable *length* only
matters for zoned storage (below), not for counting dates. When the month- or
year-difference itself is the question, that is a dedicated function —
not subtraction.

The same split governs the **difference between two timestamps**, which has two
legitimate meanings KQL keeps apart. `TIMESTAMP − TIMESTAMP` (the `−` operator)
is the **exact elapsed span**: fixed, in clock units, independent of any anchor
and of how each operand is stored, and never expressed in calendar `d mo q y`
(`50h`, not `2d2h`) — for the same reason `DATE − DATE` is never months. Between two
points in time (`INSTANT` or `EPOCH` columns, and `min`/`max` of them) it is exact
elapsed time in every model zone, across a DST change too. When an operand is a
wall-clock (a naive `TIMESTAMP`, a `TIMESTAMP_WALLCLOCK` column, the result of a
calendar operation) it is measured on the model-zone wall-clock, which is exact
whenever the model zone has no DST (UTC, the default) and the wall-clock difference
across a transition of a DST model zone (see *Daylight saving time*). When the
**calendar breakdown** is the question — years, months and days plus a clock
remainder, *anchored on the start* and end-of-month clamped — that is the
dedicated function `calendar_distance(start, end)`, the inverse of duration
addition (`start + calendar_distance(start, end) == end`). A month is 28–31 days,
so the same span from a different start can decompose differently; that anchor
dependence is precisely why it is a function and not the `−` operator.

`calendar_distance` is **projection-only**: a mixed interval (months + days +
clock) has no anchor-independent order, so the result can only be *presented*,
never compared, ordered, grouped or fed to another function. Using it outside a
`FETCH` output is a positioned validation error — use `TIMESTAMP − TIMESTAMP`
for an elapsed span you can filter or sort.

    calendar_distance("2024-06-01 09:00:00", "2024-06-03 11:00:00")  =  2d2h          (the 50h span above, on the calendar)
    calendar_distance("2025-01-01 00:00:00", "2026-05-15 12:00:00")  =  1y4mo14d12h

**A distance counts whole units that fit inside the interval, not boundaries it
crosses.** For two dates the two readings coincide, so this only shows once a time
of day is involved:

    days_between("2023-01-01 23:00:00", "2023-01-02 01:00:00")  =  0

Two hours is not a day, even though a midnight lies between them — the question is
"how many whole days lie between", the same question the table below asks, and it is
the whole-unit truncation of the exact elapsed span that `TIMESTAMP - TIMESTAMP`
gives. Counting the midnight instead would make `days_between` a calendar operation,
and the calendar view belongs to `calendar_distance` and the boundary family.

This was left implicit for a long time, and the engines duly split five to three:
DuckDB, PostgreSQL, SQL Server, Snowflake and SQLite counted the boundary, MariaDB,
Oracle and Trino the elapsed day. All eight now count the elapsed day, matching
`java.time`'s `ChronoUnit`.

Four function families make distances and boundaries explicit. All of them
are ordinary catalog functions — validated, documented and rendered per
dialect.

| family   | functions                                                                                                      | answers                                      |
|----------|----------------------------------------------------------------------------------------------------------------|----------------------------------------------|
| distance | `days_between(start, end)`, `months_between(start, end)`, `years_between(start, end)`                         | how many whole units lie between?            |
| span     | `calendar_distance`                                                                                            | how far apart, as one `y mo d` + clock span? |
| add      | `day_add`, `month_add`, `year_add`                                                                             | what is *n* units later / earlier?           |
| boundary | begin: `day_begin`, `month_begin`, `quarter_begin`, `year_begin` — end: `month_end`, `quarter_end`, `year_end` | where does the unit begin / end?             |

### Add: arithmetic with computed amounts

A duration literal (`3d`) can only express a constant. The `x_add` functions
take any expression as the amount, with exactly the clamping rules of
*Applying a duration*:

    day_add(o.order_date, o.processing_days)
    month_add("2023-01-31", 1)                  =  2023-02-28    (clamped)

### Unit boundaries: begin / end

`x_begin(value)` snaps a value down to the start of its unit — the dialect-portable
replacement for `date_trunc`. It is **type-preserving**: a `DATE` stays a `DATE`,
a `TIMESTAMP` stays a `TIMESTAMP` (time becomes `00:00:00`):

    month_begin("2024-03-17")     =  2024-03-01
    quarter_begin("2024-05-20")   =  2024-04-01
    year_begin("2024-05-20")      =  2024-01-01

`x_end(value)` returns the last **day** of the unit and **always returns a `DATE`**.
"End of a unit" as a timestamp has no precision-independent value (`23:59:59`? `.999`?),
so `end` answers the business question ("which day?") rather than committing to a last instant.
The names pair, the return types do not — and that is on purpose.

    month_end("2024-03-17")     =  2024-03-31
    month_end("2024-02-10")     =  2024-02-29    (leap year)
    quarter_end("2024-05-20")   =  2024-06-30
    year_end("2024-05-20")      =  2024-12-31

Because `end` always returns a `DATE`, `ts <= month_end(...)` is a trap: the `DATE` promotes
to midnight, cutting off everything after `00:00:00` on the last day. Use a half-open interval:

    FILTER o.ts >= month_begin("2024-03-17") AND o.ts < month_add(month_begin("2024-03-17"), 1)

`BETWEEN` with a literal upper bound that names a **day** is automatically rewritten to the same
half-open form — `expr BETWEEN lower AND upper` becomes `expr >= lower AND expr < (upper + 1d)`.

A `DATE` always names a day. A `TIMESTAMP` names an *instant*, and is only read as a day when its
time is the last one the notation can express — `TIMESTAMP_STRING` is `HH:MI:SS` with optional
milliseconds, so that means `23:59:59.999`, `23:59:59` or `23:59:00`. Any other time is the one the
author chose and is kept, with the inclusive upper bound SQL gives it:

    ... BETWEEN "1996-07-01 00:00:00" AND "1996-12-31 23:59:59"   ->  >= lower AND < 1997-01-01 00:00:00
    ... BETWEEN "1996-07-01 00:00:00" AND "1996-12-31 17:00:00"   ->  BETWEEN lower AND 1996-12-31 17:00:00

Every timestamp upper bound used to be widened to the next midnight, which was right for the first
line and silently added seven hours to the second. `23:59:00` is the one judgement call: it could
equally be that exact instant, but minute precision is not writable, so it is the only way to say
"the last minute" — and a bound meant as an exact instant is far more likely to carry a non-zero
second.

When the upper bound is a function call like `month_end(...)`, no rewrite fires and the half-open
pattern above must be written explicitly.

The rewrite applies wherever the condition stands — `FILTER`, `HAVING`, and inside a projection,
`ORDER` or `GROUP` expression that reaches it through a conditional such as `case(...)`. It used to
visit only filter and having, so the identical range meant one thing in a `FILTER` and another in a
`FETCH`; the range a query names cannot depend on where in the query it is named.

    FILTER o.order_date BETWEEN "2024-01-01" AND "2024-01-31"

rewrites to: 

    FILTER o.order_date >= "2024-01-01" AND o.order_date < "2024-02-01"

## Applying a duration

A duration is **two quantities, not a list of units**: a calendar amount
(`y q mo`, summed into months) and a day-and-clock amount (`d h m s ms`). The
calendar amount is applied first, in a **single** step, and it is the only one
that can clamp; the day-and-clock amount follows.

The two cannot be merged, because a month has no fixed number of days — this is
the same split `java.time` draws between `Period` and `Duration`. Within the
calendar amount there is nothing to keep apart: a year *is* twelve months, so
`1y1mo` is one step of thirteen months, not a year followed by a month.

    2024-02-29 + 1y1mo  =  2025-03-29      (13 months in one step)

Applying the year and the month separately would clamp on February and land on
2025-03-28 instead. `java.time` agrees: `Period.of(1, 1, 0).toTotalMonths()` is
13, and `LocalDate.of(2024, 2, 29).plus(Period.of(1, 1, 0))` is 2025-03-29.

### Clamping

Calendar steps clamp to the end of the month when the target day does not
exist:

    2023-01-31 + 1mo  =  2023-02-28      (clamped)
    2024-01-31 + 1mo  =  2024-02-29      (leap year)
    2023-01-31 + 2mo  =  2023-03-31      (no clamping needed)

The calendar amount applies **whole**, not unit by unit: `+ 2mo` is one step of
two months, which is why `2023-01-31 + 2mo` lands on March 31 while applying
`+ 1mo` twice would clamp at February and land on March 28. A duration of
`2mo` and a duration of `1mo` applied twice are different operations — and for
the same reason `1y1mo` is thirteen months at once, not two steps.

Clamping never *promotes*: a source day that is its month's last stays on the
same day number when the target month has it. `2022-09-30 + 1mo` is October 30,
not October 31. (Oracle's `ADD_MONTHS` promotes and is corrected for this.)

### Order matters — and is therefore fixed

Because clamping can occur at each step, the application order changes the
result. KQL fixes the order (largest unit first) so every expression has
exactly one answer:

    2023-03-30 + 1mo1d

largest first:  2023-03-30 + 1mo = 2023-04-30,  + 1d = 2023-05-01

Applying the day first would give `2023-03-31 + 1mo = 2023-04-30` — a
different result.

### Subtraction

Subtraction applies each component negated, in the same largest-first order.
Because of clamping, subtraction is **not the inverse of addition**:

    2023-01-31 + 1mo  =  2023-02-28
    2023-02-28 - 1mo  =  2023-01-28      (not 2023-01-31)

This is inherent to calendar arithmetic.

### TIME

A duration applied to a `TIME` wraps around midnight:

    22:00:00 + 4h  =  02:00:00

Only clock units (`h m s ms`) are allowed on `TIME` (see the algebra);
`d` and calendar units are validation errors — under wrapping, whole days
would be silent no-ops, and a silent no-op is worse than an error.

### No hidden normalization

The same rule as everywhere else in this document: components are applied
exactly as written. `1mo30d` performs a one-month step and then a thirty-day
step; it is never rewritten to `2mo`, `61d`, or anything else.

## Time zones

All KQL temporal values are **wall-clock values without a zone**. The algebra
above is zone-free by design: `+ 1d` means one **calendar** day — the same
wall-clock time on the next date — not a fixed 24-hour span. Adding a day never
changes the time-of-day digits; that is the deliberate promise.

Time zones are handled at the **storage boundary**, not in the language, and a
query crosses a zone only explicitly. Two settings say what a zone means, and
they are kept apart:

* the **catalog** says how each column *stores* time — naive, an instant, or a
  wall-clock in a named zone (chapter *Catalogs* below);
* the **model zone** says in which zone every calendar question is *answered*.

### The model zone

The model zone (default `UTC`) is the zone of the calendar. It decides

* which **day, week, month or hour** an instant falls in — `to_date(o.created_at)`,
  `hour(o.created_at)`, `month_begin(o.created_at)`, grouping by day;
* what **today** is, and what the wall-clock of **now()** reads (see *The current
  time*);
* the zone in which a timestamp **literal** is written: `"2024-04-13 00:00:00"` is
  midnight in the model zone, so it names a different instant under every model
  zone;
* the zone a result **shows**: a bare instant column comes back as the model-zone
  wall-clock.

The model zone is **not a catalog property**: the catalog describes the data, the
model zone describes who is asking. It is a setting of the engine, and it is given
**twice**, because two parties need it — the database connection, which pins the
session time zone so that engine-side clocks and zone-aware reads behave the same
for every client, and the SQL renderer, which writes the zone into the statement:

    ZoneId zone = ZoneId.of("Europe/Berlin");
    Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> engine =
            EngineBuilder.headers(
                            new PostgresqlDatabase<>("demo", connection, zone),  // pins the session
                            resolver,
                            () -> new SqlQueryRenderer(zone))                   // writes the zone
                    .build();

`EngineBuilder.build()` **refuses** a database and a renderer in different zones.
Such an engine would answer with dates and wall-clocks that are wrong by the
difference, with no error anywhere else. A dialect that cannot honour a zone
refuses it when the database or renderer is built, not in the middle of a query
(SQLite accepts UTC only, see the appendix).

### Storage declarations

Every temporal column carries one of these. They are the type encodings (the same
mechanism as the TIME encodings). UTC storage is *not* required — a declaration
states what is actually in the column:

| declaration                  | meaning                                                      | conversion                                                     |
|------------------------------|--------------------------------------------------------------|----------------------------------------------------------------|
| *naive* (no encoding)        | wall-clock in the model zone                                 | none                                                           |
| `INSTANT`                    | an absolute instant: `timestamptz`, `datetimeoffset`, …      | instant → model zone, where a calendar operation reads it      |
| `EPOCH:<unit>`               | an integer count since 1970-01-01T00:00:00Z, in `SECONDS`, `MILLIS`, `MICROS` or `NANOS` | as `INSTANT`   |
| `TIMESTAMP_WALLCLOCK:<zone>` | wall-clock in a declared named zone                          | declared zone → model zone, SQL-side at every column reference |

`INSTANT` and `EPOCH:<unit>` are two physical forms of one declaration: the same
instant stored either way compares, buckets and subtracts as equal. The choice is
storage, not meaning.

A `DATE` or a `TIME` has no zone declaration at all, for the reason in the next
section.

### DATE and TIME are never converted

A `DATE` names a calendar day and a `TIME` a time of day. Neither is a point in
time, so there is nothing to convert: whichever model zone is set, and wherever
the data was written, a `DATE` column shows the day it stores.

    FETCH c.order_date          -- 2024-03-15, in every model zone

The only way to turn an *instant* into a day is a calendar operation on the
instant (`to_date(o.created_at)` is the day in the model zone) or on an explicit
zone (`to_date(at_zone(o.created_at, 'Europe/Berlin'))`). A day is never produced
by shifting a stored day.

This is the rule OrionBelt and Apache Ossie follow, and the reason there is no
`DATE_WALLCLOCK`. An earlier version of KQL accepted `DATE_WALLCLOCK:<zone>`, which
read a stored day as a midnight in that zone and moved it into the model zone — so
a date could change day with the model zone. It was removed; a catalog that still
declares it fails to load with an error that names this rule.

### Instants are points in time until a calendar operation reads them

An `INSTANT` or `EPOCH` column stays a point in time as long as the query only
orders, compares or aggregates it. It is turned into a model-zone wall-clock at
the moment a *calendar* operation reads it:

| what the query does with the column                     | on what                                   | result                         |
|---------------------------------------------------------|-------------------------------------------|--------------------------------|
| `FETCH c.created_at`                                    | the instant; shown as the model-zone wall-clock | the instant              |
| `=`, `<`, `BETWEEN`, `ORDER`, `min`, `max`, `GROUP` on the raw column | the stored instant; a literal is turned into an instant | —  |
| a date part (`hour`, `day`, …), `to_date`, `x_begin`, `x_end`, `x_add` | the model-zone wall-clock | plain `TIMESTAMP` / `DATE`     |
| `+` / `−` a duration                                    | the model-zone wall-clock                 | plain `TIMESTAMP`              |
| `ts − ts`, both points in time                          | the instants themselves                   | `DURATION`, exact elapsed time |
| `ts − ts`, a wall-clock on either side                  | model-zone wall-clocks                    | `DURATION`, see *Daylight saving time* |
| `at_zone`, `to_utc`                                     | see *Explicit crossings*                  | plain `TIMESTAMP`              |

A value derived by a calendar operation is a **plain `TIMESTAMP`**: a model-zone
wall-clock, no longer an instant. `o.created_at + 1h` is not typed `INSTANT`, and
is read back as a wall-clock in the model zone whatever the machine's zone is.

A comparison against a **literal** reads the literal as an instant in the model
zone — rendered as the dialect's instant literal, or cast by the pinned session
zone where the engine does that itself — and leaves the column alone, so a filter
on an `INSTANT` or `EPOCH` column stays index-friendly. A `TIMESTAMP_WALLCLOCK`
column is converted SQL-side at the column, because its stored value is a local
wall-clock and cannot be compared in place.

An `EPOCH` count compared with a wall-clock that is not a literal is read in the model zone
first, so both sides are wall-clocks on one clock. No engine does that by itself: DuckDB,
PostgreSQL and SQL Server refuse to compare a number with a timestamp, and MariaDB compares the
digits and answers wrongly.

A comparison against a **wall-clock that is not a literal** — a naive column, an
expression — names the instant that wall-clock has in the model zone, and compares
the two as instants, from either side. On an engine that pins the session zone this
is what the engine does by itself; SQL Server reads a `datetime2` next to a
`datetimeoffset` as if it carried `+00:00`, so there the model zone's offset is added
explicitly (right in UTC, which needs nothing, and wrong by the offset everywhere else
without it).

The conversion applies to whatever expression stands where a function wants a date or
a timestamp, not only to a bare column: `hour(coalesce(c.created_at, c.shipped_at))`
and `hour(max(c.created_at))` read the instant in the model zone like `hour(c.created_at)`
does, and an `EPOCH` column in such a position is turned into a timestamp first.

### The current time

`now()`, `clock_now()` and `today()` follow the model zone like everything else:

* `now()` — the current instant as a `TIMESTAMP`: the wall-clock in the model
  zone. Fixed for the statement on engines that distinguish it (PostgreSQL,
  MariaDB).
* `clock_now()` — the clock read at the moment of the call where the engine has one
  (`clock_timestamp()`, `SYSDATE()`); on the other engines it is `now()`.
* `today()` — the **date in the model zone**: `now()` cast to a `DATE`.

At 23:30 UTC it is already 13:30 on the *next* date in `Pacific/Kiritimati`
(UTC+14) and still the same day in `Pacific/Pago_Pago` (UTC−11): `today()` answers
for the model zone. An engine's own `CURRENT_DATE` answers for the *server's* zone,
which differs between machines — and, on SQL Server, `GETDATE()` and
`CURRENT_TIMESTAMP` do the same. KQL therefore never renders them.

What each dialect renders for model zone `UTC`; for another zone the zone is
named instead (`timezone('Europe/Berlin', …)`, `AT TIME ZONE 'W. Europe Standard
Time'`, `CONVERT_TIMEZONE('Europe/Berlin', …)`):

| dialect    | `now()`                                                              | `today()`                                  |
|------------|----------------------------------------------------------------------|--------------------------------------------|
| DuckDB     | `timezone('UTC', CURRENT_TIMESTAMP)`                                 | `CAST(now AS DATE)`                        |
| PostgreSQL | `timezone('UTC', statement_timestamp())`                             | `CAST(now AS DATE)`                        |
| Oracle     | `CAST((CURRENT_TIMESTAMP AT TIME ZONE 'UTC') AS TIMESTAMP)`          | `TRUNC(now)`                               |
| SQL Server | `CAST(SWITCHOFFSET(SYSDATETIMEOFFSET(), '+00:00') AS datetime2)`     | `CAST(now AS DATE)`                        |
| MariaDB    | `CONVERT_TZ(CURRENT_TIMESTAMP, @@session.time_zone, '+00:00')`       | `CAST(now AS DATE)`                        |
| Trino      | `CAST(CURRENT_TIMESTAMP AT TIME ZONE 'UTC' AS TIMESTAMP)`            | `CAST(now AS DATE)`                        |
| Snowflake  | `CAST(CONVERT_TIMEZONE('UTC', CURRENT_TIMESTAMP) AS TIMESTAMP_NTZ)`  | `CAST(now AS DATE)`                        |
| SQLite     | `CURRENT_TIMESTAMP` (UTC only)                                       | `CURRENT_DATE` (UTC only)                  |

### Explicit crossings

Crossing zones is always **explicit**; there is no implicit conversion anywhere.

* `at_zone(ts, 'Europe/Berlin')` — `ts` is a model-zone wall-clock (an `INSTANT`
  column is read as one); the result is the same instant as a wall-clock in Berlin.
  This is the function to use before day-bucketing:
  `to_date(at_zone(o.created_at, 'Europe/Berlin'))` is "the order day in Berlin",
  whatever the model zone is.
* `to_utc(ts, 'Europe/Berlin')` — the inverse: `ts` is a wall-clock in Berlin; the
  result is the same instant as a model-zone wall-clock (UTC in the default model).

A `DATE` given to either is its midnight, as in a comparison with a `TIMESTAMP`
(*Comparisons*): `to_utc(c.order_date, 'America/New_York')` is midnight in New York, in the
model zone. Both work on a compound value (`at_zone(c.ts + 10h, 'UTC')`). SQLite rejects
them: it has no time-zone database.

### Daylight saving time: where the 23- and 25-hour days went

In zones that observe DST, one calendar day per year has 23 wall-clock hours and
one has 25. A zone-free algebra can only deal with that one way, and KQL does:
**all temporal arithmetic is wall-clock arithmetic in the model zone.**

* `d` is a **calendar** unit: `+ 1d` means "the same wall-clock time on the next
  date" (`java.time` `plusDays`). On the wall-clock timeline a day is 24 hours, so
  `+ 1d` and `+ 24h` give the same result, on every kind of column. Neither means
  "physically 24 hours later" across a transition: that distinction does not exist
  in a wall-clock algebra, so there is no way to write it by accident.
* A difference between two **points in time** (`INSTANT`, `EPOCH`) is the **exact
  elapsed time**, in every model zone: the two instants of the repeated fall-back
  hour are `1h` apart, however the zone reads them. A difference with a
  **wall-clock** on either side is a wall-clock difference: the instant is read in
  the model zone first, so both sit on one clock, and `2024-03-09 12:00` to
  `2024-03-10 12:00` is `24h` on it although New York was 23 hours older in between.
* An instant that is *stored* is exact. It is the **calendar reading** of it that
  lives in the model zone: ordering and comparing the raw column is
  chronological, whatever the zone.

Which behaviour you get is the model-zone setting:

* model zone **UTC** (the default), or any fixed-offset zone: no DST anywhere —
  differences are exact elapsed time, day-bucketing follows UTC days.
* model zone = a **business zone** (e.g. `Europe/Berlin`): day-bucketing matches
  the business calendar; differences of two points in time are still elapsed
  time, those that involve a wall-clock spanning the two transition nights per
  year are wall-clock.

Wall-clock storage also inherits the inherent DST ambiguity: one nonexistent and
one doubled hour per year in a zone with DST.

* **The doubled hour (fall-back)** is read as its **first occurrence**, the
  daylight-saving side (`java.time`'s earlier offset), on every dialect. A
  `TIMESTAMP_WALLCLOCK(America/New_York)` value `2024-11-03 01:30` is `05:30Z`.
  The engines do not agree on their own — measured with the named-zone conversion
  each one has: DuckDB, PostgreSQL and Oracle take the later occurrence (`06:30Z`),
  MariaDB, Trino and Snowflake the earlier — so the dialects convert natively, convert the
  result an hour earlier back, and keep the earlier instant when it lands on the same
  wall-clock. The length of the repeat is taken from the zone's own rules, so Lord Howe Island's
  30 minutes work like New York's hour (measured natively there, DuckDB, PostgreSQL and Trino
  took the later occurrence and MariaDB the earlier). A zone that never goes back gets no extra SQL
  at all. A column declared in
  the model zone itself is not converted and needs none of this.
* **The nonexistent hour (spring-forward)** is shifted forward by the length of the skip, as
  `java.time` does: `2024-03-10 02:30` in New York is `03:30` daylight time, `07:30Z`. The
  engines on their own do three different things — DuckDB, PostgreSQL, SQL Server, Snowflake and Trino
  shift it, MariaDB moves it to the instant of the change (`07:00Z`), and Oracle refuses it with
  ORA-01878 — so MariaDB reads such a value an interval of the skip earlier, where it exists, and adds
  the skip, and Oracle asks `VALIDATE_CONVERSION` (12.2 and later), which answers whether the value with its zone
  is a timestamp without raising, and reads a nonexistent one after the skip. The length comes from the zone's rules
  (30 minutes on Lord Howe Island).

Both rules cost SQL: a declared wall-clock column is written as a `CASE` that
repeats the conversion, so the statement for a `TIMESTAMP_WALLCLOCK` column is several
times longer than the plain conversion. It is what makes the overlap hour portable, and
it appears only for a zone that has one. The expression is 320 to 560 characters per
conversion, depending on the dialect. Measured with `max(<conversion>)` over generated rows,
the CASE costs about twice the plain conversion on DuckDB (5 M rows: 0.16 s plain, 0.30 s CASE)
and about six times on PostgreSQL (2 M rows: 0.18 s and 1.2 s above the row scan), a few hundred
nanoseconds per converted row; the other engines were not measured. A column in the model zone
itself is not converted at all.

A value that is only displayed could be shifted when the result is read, in Java, where
`LocalDateTime.atZone` follows the same two rules on every dialect. That is not done: the SQL
would then no longer say what the result means, and a filter, a grouping or a calendar function on
the same column must convert in SQL anyway.

### Presentation and localization are a separate layer

Localized rendering — date/time formats, percentages, currencies — happens
when **reading JDBC results**, after SQL execution. It is not part of KQL or
of SQL generation, and it must stay that way:

* **Formatting never changes a value.** `31.01.2024` and `2024-01-31` are the
  same DATE; a locale must not silently convert zones or shift day
  boundaries. Anything that changes the value (zone conversion, rounding) is
  semantics and belongs in the query, where it is visible and testable.
* Because zone and locale are both kept out of the algebra, the generated SQL
  is identical for every user; only the presentation of the result set
  differs. That keeps transpilation deterministic and tests meaningful.

## Catalogs: declaring how time is stored

KQL trusts the catalog. The **storage declaration** of a column is metadata that
the engine cannot check: a wrong one gives wrong values and no error. This chapter
is for whoever writes or generates a catalog.

### Where the declaration lives

In the schema (`db.json`), on the `concept` of each column. Three fields matter:

    {
      "name": "created_at",
      "concept": {
        "typeFamily": "TIMESTAMP",        // the KQL type: DATE, TIME, TIMESTAMP
        "dialectType": "TIMESTAMPTZ",     // what the database calls it
        "typeEncoding": "INSTANT"         // how the value is stored; absent = naive
      }
    }

`typeFamily` is what the column *is* to a query; `typeEncoding` is how it is
*stored*. Each encoding binds to exactly one family, and the schema parser checks
that against the declared family: `INSTANT` on a `DATE` column is an error.

### Choosing the declaration

Ask what the column holds, not what the database calls it:

| the column holds                                  | typical database types                                                                                   | declare                       |
|---------------------------------------------------|----------------------------------------------------------------------------------------------------------|-------------------------------|
| a calendar day                                    | `DATE`                                                                                                   | `DATE`, no encoding           |
| a time of day                                     | `TIME`                                                                                                   | `TIME`, no encoding           |
| a timestamp written in the model zone             | PostgreSQL `timestamp`, Oracle `TIMESTAMP`, SQL Server `datetime2`, MariaDB `DATETIME`, Snowflake `TIMESTAMP_NTZ`, DuckDB `TIMESTAMP` | `TIMESTAMP`, no encoding (naive) |
| a timestamp written in **another** zone           | the same types, loaded by a system that writes local time                                                | `TIMESTAMP_WALLCLOCK:<zone>`  |
| an absolute instant                               | PostgreSQL `timestamptz`, Oracle `TIMESTAMP WITH TIME ZONE`, SQL Server `datetimeoffset`, Snowflake `TIMESTAMP_TZ` / `TIMESTAMP_LTZ`, Trino `timestamp with time zone`, DuckDB `TIMESTAMPTZ`, **MariaDB `TIMESTAMP`** | `INSTANT`                     |
| an instant as a number                            | an integer: Unix seconds, Java milliseconds                                                              | `EPOCH:SECONDS`, `EPOCH:MILLIS`, `EPOCH:MICROS` or `EPOCH:NANOS` |
| a day as a number                                 | an integer of days since 1970-01-01                                                                      | `DATE_FROM_EPOCH_DAY`         |

A *time of day* stored other than as `TIME` has its own encodings, none of which
involve a zone: `TIME_SECONDS_FROM_MIDNIGHT`, `TIME_FROM_INTEGER` (`HHMMSS`),
`TIME_FROM_STRING` (`'HH:MM:SS'`), `TIME_FROM_TIMESTAMP`, `TIME_FROM_DATE`.

Two cases need care:

* **Naive means "in the model zone"**, not "in UTC". A catalog whose naive columns
  were written in UTC is correct for the default model zone and for no other. If
  the data's zone and the model zone differ, declare the column
  `TIMESTAMP_WALLCLOCK:<the zone it was written in>`; the engine then converts it
  into the model zone, and the column stays comparable with every other column.
* **MariaDB's `TIMESTAMP` is an instant**, converted to the session zone on every
  read and write; a wall-clock belongs in a `DATETIME`. Because the session is
  pinned to the model zone, a wall-clock kept in a `TIMESTAMP` moves with it.

### What the catalog refuses

A catalog is checked when it is read, so a wrong spelling fails there:

* `DATE_WALLCLOCK:<zone>` — removed. *"A DATE is a calendar day and is never
  converted between time zones."* Declare the column as a plain `DATE`, or as a
  `TIMESTAMP` if it holds an instant.
* `EPOCH:<unit>` with a unit other than `SECONDS`, `MILLIS`, `MICROS` or `NANOS`
  (`EPOCH:DAYS`, `EPOCH:MINUTES`, a misspelling). Any other unit used to be accepted
  and read as seconds, which shifted every value by a factor instead of failing.
* a zone name that is not a valid time-zone identifier.

### A wrong declaration is silent

* A `timestamptz` declared as a naive `TIMESTAMP` is read as though it were
  already a model-zone wall-clock: values shift by the session offset.
* A naive column written in New York, left naive in a UTC model, is wrong by four
  or five hours, and a day boundary is wrong for those hours of every day.
* A column declared `INSTANT` whose backend type has lost the instant (Trino over a
  connector that exposes a naive `timestamp`) cannot be brought back by any model
  zone.

The test that finds all of these is cheap: query the column under two model zones
far apart (`Pacific/Kiritimati` and `Pacific/Pago_Pago` are 25 hours apart, so they
are never on the same date). A **naive or wall-clock** column shows the same text in
both. An **instant** shows the same instant, 25 hours apart on the wall-clock. A
`DATE` shows the same day. A column that behaves differently from its declaration is
declared wrongly. The shared test `ModelZoneContract` in `koryki-testkit` runs
exactly these cases against a catalog.

### Coming from another semantic layer

| OrionBelt                                   | Apache Ossie     | KQL catalog                                                              |
|---------------------------------------------|------------------|--------------------------------------------------------------------------|
| `queryTimezone`                             | —                | the **model zone**: a setting of the engine, not of the catalog          |
| `defaultTimezone` (the zone naive timestamps were written in) | — | `TIMESTAMP_WALLCLOCK:<zone>` on each such column, when it differs from the model zone |
| `date`                                      | `Date`           | `DATE`. Never converted                                                  |
| `time`                                      | `Time`           | `TIME`. Never converted                                                  |
| `timestamp`                                 | `DateTime`       | `TIMESTAMP`, naive                                                       |
| `timestamp_tz`                              | `DateTimeTz`     | `TIMESTAMP` with `INSTANT`                                               |
| `time_tz`                                   | —                | no equivalent: a time of day with an offset is not an instant            |

The one rule all three share is the one that makes a mapping safe: **a date and a
time of day are never converted between zones; an instant is read in the zone of
the query.**

# Appendix: dialect implementation notes

## ORACLE

### INTERVAL

Oracle has no single interval type. It splits the two unit classes into separate
types — `INTERVAL YEAR TO MONTH` and `INTERVAL DAY TO SECOND` — each with its own
literal form:

    duration   INTERVAL YEAR TO MONTH     -- INTERVAL '2-6' YEAR TO MONTH        (2y 6mo)
    break_time INTERVAL DAY TO SECOND      -- INTERVAL '2 05:00:00' DAY TO SECOND (2d 5h)

### TIME

Oracle has no `TIME` type; use `DATE` or `TIMESTAMP`.

### Time zones

Zones are converted with `AT TIME ZONE` and region names (`'Europe/Berlin'`).
`now()` is `CURRENT_TIMESTAMP` — a value in the *session* zone — moved into the
model zone and cast to `TIMESTAMP`; `today()` truncates it. An *instant* column is
a `TIMESTAMP WITH TIME ZONE`, a naive one a `TIMESTAMP`.

## DUCKDB

### INTERVAL

DuckDB has a **single** native `INTERVAL` type. It stores three independent
fields — **months, days, microseconds** — and, like a KQL `DURATION`, never
normalizes across them: `INTERVAL '1 month 30 days'` stays one month and thirty
days, not two months and not sixty-one days. The three fields line up with the
KQL unit classes plus the standalone day:

* month-family units (`y q mo`) read only the **months** field
* the `day` unit reads only the **days** field — a day is **not** 86 400 s
* clock units (`h m s ms`) reduce from **microseconds**

The DuckDB JDBC driver has no interval value class, so any INTERVAL — a native
interval column or a bare duration expression — reads back as DuckDB's verbose
string (`1 year 2 months 3 days 04:05:06.789`, `4 days 05:06:07`, `00:01:30`),
which koryki parses to the canonical `(value, unit)` list.

#### Cross-class ordering is dialect-defined

koryki refuses an anchor-independent ordering of its **own** durations across
unit classes (`1mo` vs `30d`, `1d` vs `25h`) — see *Comparisons* in the main
document. It does **not** impose that rule on a **native** `INTERVAL` column:
DuckDB carries its own total order over intervals (a 30-day month, a 24-hour
day), so a cross-class comparison against a native interval is left to the
engine and is therefore **dialect-defined, not portable**.

## MARIADB

### INSTANT — zone conversion

MariaDB has no `timestamptz`. An *instant* column is a plain `TIMESTAMP`, which
MariaDB stores as UTC and converts to the **session** time zone on every read
and write. koryki pins the session zone on each connection to the model zone: a
**numeric offset** (`SET time_zone = '+00:00'`) for UTC and fixed-offset zones,
which works without the server's `mysql.time_zone*` tables being loaded, and the
zone's name for a region zone (`'Europe/Berlin'`), which needs them. Because the
value the driver returns is therefore already the model-zone wall-clock value, the
`readInstant` hook reads it as a **naive model-zone** timestamp and applies no
further shift. (The base `getObject(OffsetDateTime.class)` would re-stamp that
wall-clock with the JVM offset and move the instant — hence the override.)

`now()` and `today()` read `CURRENT_TIMESTAMP` (`SYSDATE()` for `clock_now()`) in the
session zone and move it into the model zone with
`CONVERT_TZ(…, @@session.time_zone, '<model zone>')`; `FROM_UNIXTIME` of an `EPOCH`
column likewise shows the instant in the session zone.

### Naive columns are DATETIME

A `TIMESTAMP` is an instant that follows the session zone; a **wall-clock** does
not. A wall-clock kept in a `TIMESTAMP` — `*_WALLCLOCK` or naive — therefore moves
with the model zone, because the session is pinned to it: `2024-03-15 14:30:50`
loaded under UTC reads back as `10:30:50` under `America/New_York`. Declare
wall-clock and naive columns as `DATETIME`, and only instants as `TIMESTAMP`. Under
a UTC model zone the two behave alike, which is how a wrong table survives until the
first non-UTC model.

#### Named-zone (wall-clock) conversion

Declared-zone → model-zone conversion for a `TIMESTAMP_WALLCLOCK` column is done
SQL-side with `CONVERT_TZ(col, '<declared>', '<model>')` at every column
reference. `CONVERT_TZ` with **named** zones requires the server's time-zone tables
(`mysql.time_zone*`) to be populated; the numeric-offset session pinning above does
not. For a zone the server does not know — measured with an invalid name, which is what
missing tables look like to it — `CONVERT_TZ` answers `NULL` and not an error, so a wall-clock
column whose declared zone is a region reads as missing; the dialect converts through
`'+00:00'` for the UTC half of the overlap rule for that reason, and still needs the tables
for the region name.

## SQL SERVER

SQL Server converts zones with `AT TIME ZONE`, which takes **Windows** zone names
(`Eastern Standard Time`), not IANA identifiers. The dialect carries a table from
IANA to Windows names, and a zone it does not list — as a model zone or in a
`TIMESTAMP_WALLCLOCK` declaration — is **refused** with an error that names the
zone, never guessed. `UTC` needs no name (`SWITCHOFFSET(…, '+00:00')`). Zones that
share a Windows name must have the same rules; a test compares their offsets over two
years, which is the one mistake in the table that does not need the server to be found.

A `datetimeoffset` compared with a `datetime2` reads the second as if it carried
`+00:00`, so a wall-clock that meets an instant in a comparison is given the model
zone's offset first (`CAST(x AS datetime2) AT TIME ZONE '<name>'`). The calendar
functions on a `datetimeoffset` (`DATEPART`) read the offset it was stored with, so a
point in time is moved into the model zone before they read it, whatever the argument
expression is.

An *instant* column is a `datetimeoffset`. `now()` is `SYSDATETIMEOFFSET()` moved
into the model zone; `GETDATE()` and `CURRENT_TIMESTAMP` are a `datetime` in the
**server's** zone, so they are not used. The temporal column types are `datetime2`
for naive values and `datetimeoffset` for instants.

## SNOWFLAKE

Zones are named by IANA identifier. `now()` is
`CONVERT_TIMEZONE('<model zone>', CURRENT_TIMESTAMP)` cast to `TIMESTAMP_NTZ`. A
naive column is `TIMESTAMP_NTZ`; an instant is `TIMESTAMP_TZ` or `TIMESTAMP_LTZ`.

## TRINO

An *instant* is only an instant if the Trino type is `timestamp with time zone`.
Trino federates, and a connector whose backend has no zone-aware timestamp (the
MariaDB connector, for one) exposes a naive `timestamp`: the instant is gone before
the engine sees it, and no model zone can bring it back. Such a column is read as
the wall-clock the connector shows. Zone-aware backends (PostgreSQL, Oracle, SQL
Server) keep the type.

An `EPOCH` column is read with `from_unixtime(x, '<model zone>')`, which names the
zone, so the result does not depend on the Trino session.

## SQLITE

### No time zones

SQLite has no date/time types and **no time-zone database**. The consequences
run through the whole temporal layer:

* the **model zone must be UTC**: building a renderer or a database for any other
  zone fails at once, with the zone in the message. `now()` and `today()` are
  `CURRENT_TIMESTAMP` and `CURRENT_DATE`, which are UTC;
* *wall-clock(zone)* storage (`TIMESTAMP_WALLCLOCK`) is **rejected at validation
  time** — there is no named-zone conversion to apply.
  The explicit `at_zone()` / `to_utc()` functions are rejected for the same
  reason. Wall-clock fixtures therefore `ignore` SQLite;
* *instant* columns come back as ISO-8601 **text** carrying an explicit UTC
  suffix (`2024-01-31 14:30:00+00`); the `readInstant` hook normalizes that to
  an absolute `Instant`;
* temporal **literals** are emitted as plain quoted strings (`'2024-01-31'`,
  `'2024-01-31 14:30:00'`) — SQLite has no ANSI typed literals (`DATE '…'`);
* duration arithmetic uses SQLite's `date()` / `datetime()` modifiers — with
  explicit **end-of-month clamping** for month steps, since `'+N months'`
  overflows (`2025-12-31 +2mo` → `2027-03-03`) — rather than a native
  `INTERVAL` type.
