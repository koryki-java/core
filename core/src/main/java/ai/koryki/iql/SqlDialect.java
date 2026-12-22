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

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.catalog.types.*;
import ai.koryki.iql.functions.ConditionalReconciler;
import ai.koryki.iql.functions.Fixity;
import ai.koryki.iql.functions.FunctionDefinition;
import ai.koryki.iql.functions.FunctionRenderer;
import ai.koryki.iql.functions.SqlTemplate;
import ai.koryki.iql.functions.StandardFunctions;
import ai.koryki.iql.query.Duration;
import ai.koryki.iql.query.Expression;
import ai.koryki.iql.query.Function;
import ai.koryki.iql.typing.BooleanEncodings;
import ai.koryki.iql.typing.EpochEncodings;
import ai.koryki.iql.typing.InstantEncodings;
import ai.koryki.iql.typing.IntervalEncodings;
import ai.koryki.iql.typing.TimeEncodings;
import ai.koryki.iql.validate.Violation;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

public interface SqlDialect {

    /**
     * An identifier as this dialect must read it: bare where it accepts a bare name, quoted where
     * it does not.
     *
     * <p><b>The one place the decision is made.</b> It used to be a private helper copied
     * byte-for-byte into {@code SqlQueryRenderer} and {@code SqlSelectRenderer}, and that is
     * exactly how the CTE column list came to be emitted raw: the fix was applied twice and the
     * call site that belonged to neither copy was never found. One method means a position that
     * forgets to call it is the only way left to get this wrong.
     *
     * <p><b>Conditional rather than always.</b> Quoting every name would be the tidier rule, but it
     * changes what thousands of existing assertions and goldens expect, and - on Oracle and
     * Snowflake - what the name actually resolves to. Quoting only where it is needed leaves every
     * ordinary query byte-for-byte as it was and fixes exactly the case that was broken. The vast
     * majority of rendered SQL is untouched by any of this: the catalogs hold lowercase names, and
     * all eight engines either fold an unquoted name or ignore case, so a bare lowercase name
     * resolves everywhere.
     *
     * <p><b>A quoted name is rendered unfolded</b>, and the reasoning took a wrong turn before it
     * landed here. The tempting argument is: Oracle and Snowflake fold unquoted names up, so a
     * quoted name must be written upper-cased. It is wrong, and Snowflake said so - {@code Object
     * '"KORYKI TEST UMSATZ 2026"' does not exist}. What the argument misses is that folding only
     * ever applies to a name written <em>without</em> quotes. A name that could not have been
     * written bare was created quoted and is stored exactly as typed, so rendering it unchanged is
     * the only thing that can match.
     *
     * <p>That holds outright for a name carrying a space or a special character. For one that is
     * merely mixed case it is a contract rather than a deduction - {@code CREATE TABLE Betrag}
     * parses unquoted on Oracle and stores {@code BETRAG} - and since nothing here introspects a
     * database (the catalogs are hand-maintained JSON), the renderer cannot tell the two apart. The
     * contract is stated where the value is authored: an entity's {@code table} and an attribute's
     * {@code column} carry the <em>exact stored spelling</em>.
     *
     * <p>Qualified names never arrive here as one string; the callers build them as {@code
     * renderIdentifier(alias) + "." + renderIdentifier(column)}, so {@code "Umsatz 2026"."Order
     * Date"} comes out correctly rather than as one quoted blob.
     *
     * @param mode the caller's forced form, or {@link Identifier#lowercase} for the usual path
     */
    default String renderIdentifier(Identifier mode, String name) {

        if (mode.isQuoted()) {
            // The caller asked for quoted output and chose the case with it; that choice wins.
            return quote(Identifier.bare(mode, name));
        }
        // Judged on the name as the catalog holds it, NOT on the folded form: folding to lower case
        // first would hide the very difference that makes "Betrag" need quotes. The string that
        // decides is the string that is emitted -- the two used to be derived separately, which
        // left them free to disagree the moment a dialect changed one of them.
        String bare = Identifier.bare(Identifier.quoted, name);
        if (Identifier.needsQuoting(bare) || isReserved(bare)) {
            return quote(bare);
        }
        return Identifier.normal(mode, name);
    }

    /**
     * How many names may stand in front of a table: {@code schema.table} is one, {@code
     * db.schema.table} two. The renderer refuses a deeper qualifier than the dialect can write,
     * rather than emit SQL the engine reads as something else.
     */
    default int maxQualifierParts() {
        return 2;
    }

    /**
     * Words this engine will not accept as a bare identifier.
     *
     * <p>A dialect property, because no two of the eight agree. The shared baseline is the SQL
     * standard's list; Oracle adds {@code date}, {@code level}, {@code number} and some forty more,
     * MariaDB adds {@code key} and {@code index}, SQL Server adds {@code key} and {@code top}. One
     * union of all of them would be wrong in the other direction - it quotes a name on the seven
     * engines that take it bare, and quoting is not free: on Oracle and Snowflake it changes which
     * column the name resolves to.
     *
     * <p>The previous single list was documented as holding "the genuinely reserved words and no
     * more", and argued against {@code date} on the grounds that it "is not reserved in any of the
     * eight engines here". Oracle reserves it.
     */
    default boolean isReserved(String name) {
        return isStandardReserved(name);
    }

    /**
     * The SQL-standard reserved words - the baseline every dialect starts from.
     *
     * <p>Deliberately the standard's list and no more. An engine that reserves further words says
     * so itself by overriding {@link SqlDialect#isReserved(String)}: putting Oracle's {@code date}
     * or MariaDB's {@code key} here would quote them on the seven engines that accept them bare,
     * for nothing.
     */
    public static boolean isStandardReserved(String name) {
        return name != null && RESERVED.contains(name.toLowerCase(Locale.ROOT));
    }

    static final Set<String> RESERVED =
            Set.of(
                    "all",
                    "and",
                    "any",
                    "as",
                    "asc",
                    "between",
                    "both",
                    "by",
                    "case",
                    "cast",
                    "check",
                    "collate",
                    "column",
                    "constraint",
                    "create",
                    "cross",
                    "current_date",
                    "current_time",
                    "current_timestamp",
                    "current_user",
                    "default",
                    "deferrable",
                    "desc",
                    "distinct",
                    "do",
                    "else",
                    "end",
                    "except",
                    "exists",
                    "false",
                    "fetch",
                    "filter",
                    "for",
                    "foreign",
                    "from",
                    "full",
                    "grant",
                    "group",
                    "having",
                    "in",
                    "initially",
                    "inner",
                    "intersect",
                    "into",
                    "is",
                    "join",
                    "lateral",
                    "leading",
                    "left",
                    "like",
                    "limit",
                    "natural",
                    "not",
                    "null",
                    "offset",
                    "on",
                    "only",
                    "or",
                    "order",
                    "outer",
                    "over",
                    "overlaps",
                    "partition",
                    "placing",
                    "primary",
                    "qualify",
                    "references",
                    "returning",
                    "right",
                    "select",
                    "similar",
                    "some",
                    "symmetric",
                    "table",
                    "then",
                    "to",
                    "trailing",
                    "true",
                    "union",
                    "unique",
                    "user",
                    "using",
                    "values",
                    "when",
                    "where",
                    "window",
                    "with");

    /**
     * Wraps an identifier in this dialect's quotes.
     *
     * <p>The standard says double quotes and most engines agree, but not all: MariaDB and MySQL use
     * backticks unless {@code ANSI_QUOTES} is set, and SQL Server uses brackets - which is why this
     * is a method and not a character. A quote inside the name is escaped by doubling it, the one
     * convention they share.
     */
    default String quote(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }

    /**
     * The function renderer for this dialect. The default is the shared, dialect-neutral canonical
     * set; dialects that add or replace functions override this to return their own {@code static
     * final} renderer (assembled once at class load).
     */
    default FunctionRenderer getFunctionRenderer() {
        return StandardFunctions.canonical();
    }

    /**
     * Validators for constructs this dialect cannot express — the counterpart to {@link
     * #getFunctionRenderer()} for everything that is not a function.
     *
     * <p>A dialect declares an unsupported <em>function</em> through its renderer, and {@code
     * FunctionValidator} turns that into a {@link ai.koryki.iql.validate.Violation} with category
     * {@link ai.koryki.iql.validate.Violation#UNSUPPORTED}. Language constructs have no such
     * declaration: {@code GROUP BY ROLLUP} is emitted by the shared renderer for every dialect, so
     * a dialect that lacks it fails only when the driver rejects the finished SQL — with the
     * server's message and no position in the query.
     *
     * <p>Validators returned here run in the analysis stage alongside the core ones, so the query
     * fails before execution with a located violation. They must use category {@code UNSUPPORTED}:
     * that is what marks a failure as "this dialect cannot express this query" rather than "this
     * query is wrong", and it is what lets a shared test fixture be skipped for this dialect
     * instead of failing (see {@code ValidateException#isOnlyUnsupported}).
     *
     * @param context schema, alias scopes, catalog and source positions — see {@link
     *     ai.koryki.iql.validate.ValidationContext}
     * @return the dialect's validators; empty by default
     */
    default List<Collector<List<Violation>>> validators(
            ai.koryki.iql.validate.ValidationContext context) {
        return List.of();
    }

    /**
     * {@code TIME 'HH:mm:ss[.SSS]'} — via {@link #plainTime}, not {@code LocalTime.toString()}.
     * That form omits the seconds when they are zero ({@code TIME '12:00'}), which is a shape a
     * database is free to reject: SQL Server does, which is why {@code MssqlDialect} had to
     * override this in the first place. Four dialects still take the default, and it held only
     * because those four happen to accept it.
     */
    default String timeLiteral(LocalTime time) {
        return "TIME '" + plainTime(time) + "'";
    }

    default String dateLiteral(LocalDate date) {
        return "DATE '" + date + "'";
    }

    /**
     * {@code TIMESTAMP 'yyyy-MM-dd HH:mm:ss[.SSS]'} — see {@link #timeLiteral} for why not
     * toString().
     */
    default String timestampLiteral(LocalDateTime dateTime) {
        return "TIMESTAMP '" + plainTimestamp(dateTime) + "'";
    }

    /**
     * Renders {@code instant} as this dialect's instant literal, for an {@code INSTANT} ({@code
     * timestamptz}) column compared against a literal (docs/TEMPORAL.md). The default presents it
     * as the model-zone wall-clock value (correct where the session zone is pinned to the model
     * zone, or where the INSTANT column surfaces naive); dialects whose instant columns need an
     * explicit offset (e.g. SQL Server {@code DATETIMEOFFSET}) override it.
     */
    default String instantLiteral(java.time.Instant instant, java.time.ZoneId modelZone) {
        return timestampLiteral(java.time.LocalDateTime.ofInstant(instant, modelZone));
    }

    /**
     * How far this engine can represent a duration as a <em>value</em> — not as an operand of date
     * arithmetic, where no interval is ever built.
     *
     * <p>Declared rather than discovered, so the violation is positioned and appears in the
     * documentation, instead of the database rejecting the finished statement. See {@link
     * ai.koryki.iql.validate.DurationValueValidator}.
     */
    enum IntervalSupport {
        /** One interval type spanning all units — DuckDB, PostgreSQL, Snowflake. */
        FULL,
        /**
         * {@code YEAR TO MONTH} and {@code DAY TO SECOND}, with no type spanning both — Oracle,
         * Trino.
         */
        SPLIT,
        /**
         * No interval type; {@code INTERVAL} exists only inside date arithmetic — MariaDB, SQL
         * Server, SQLite.
         */
        NONE
    }

    /**
     * @see IntervalSupport
     */
    default IntervalSupport intervalSupport() {
        return IntervalSupport.FULL;
    }

    /**
     * What this engine can do with nested values: the kinds of value a selector may reach into,
     * whether a JSON position may count from the end, and whether a lambda may be applied to a list
     * made from a JSON array. Declared rather than discovered, like {@link #intervalSupport()}, so
     * that a use the engine cannot express is a positioned violation of the query and the support
     * matrix of {@code docs/NESTED.md} is generated from it.
     *
     * @param name the engine as a message names it
     * @param selectable the families a selector may be applied to: ARRAY, STRUCT, MAP, JSON
     * @param comparable the families the engine takes as an operand of a comparison, a grouping, an
     *     ordering or {@code min} / {@code max}: Oracle rejects a collection in all of them
     * @param jsonFromEnd whether a JSON path can count from the end ({@code t.doc@-1})
     * @param lambdaOverJsonList whether {@code list_transform} and its kind take a list that is a
     *     JSON array declared in the catalog
     * @param unnestPosition whether a list made into rows has the position of its elements, {@code
     *     ordinal}: Oracle has none for the elements of a collection in a lateral join
     * @param unnestCondition whether a condition on the rows of an outer {@code unnest} can be part
     *     of its join, so that the parent without a passing element is kept: Trino, Snowflake,
     *     Oracle and SQL Server cannot
     */
    record NestedSupport(
            String name,
            java.util.Set<CoreTypeFamily> selectable,
            java.util.Set<CoreTypeFamily> comparable,
            boolean jsonFromEnd,
            boolean lambdaOverJsonList,
            boolean unnestPosition,
            boolean unnestCondition) {

        private static java.util.Set<CoreTypeFamily> all() {
            return java.util.EnumSet.of(
                    CoreTypeFamily.ARRAY,
                    CoreTypeFamily.STRUCT,
                    CoreTypeFamily.MAP,
                    CoreTypeFamily.JSON);
        }

        /** Everything, as DuckDB has it. */
        public static NestedSupport full(String name) {
            return new NestedSupport(name, all(), all(), true, true, true, true);
        }

        /** An engine with JSON and no other nested value. */
        public static NestedSupport jsonOnly(String name, boolean jsonFromEnd) {
            return new NestedSupport(
                    name,
                    java.util.EnumSet.of(CoreTypeFamily.JSON),
                    java.util.EnumSet.of(CoreTypeFamily.JSON),
                    jsonFromEnd,
                    true,
                    true,
                    true);
        }

        public NestedSupport without(CoreTypeFamily family) {
            java.util.Set<CoreTypeFamily> rest = java.util.EnumSet.copyOf(selectable);
            rest.remove(family);
            java.util.Set<CoreTypeFamily> compare = java.util.EnumSet.copyOf(comparable);
            compare.remove(family);
            return new NestedSupport(
                    name,
                    rest,
                    compare,
                    jsonFromEnd,
                    lambdaOverJsonList,
                    unnestPosition,
                    unnestCondition);
        }

        /**
         * The engine rejects a value of this kind as an operand of a comparison, a grouping, an
         * ordering.
         */
        public NestedSupport notComparable(CoreTypeFamily family) {
            java.util.Set<CoreTypeFamily> compare = java.util.EnumSet.copyOf(comparable);
            compare.remove(family);
            return new NestedSupport(
                    name,
                    selectable,
                    compare,
                    jsonFromEnd,
                    lambdaOverJsonList,
                    unnestPosition,
                    unnestCondition);
        }

        public NestedSupport withoutJsonFromEnd() {
            return new NestedSupport(
                    name,
                    selectable,
                    comparable,
                    false,
                    lambdaOverJsonList,
                    unnestPosition,
                    unnestCondition);
        }

        public NestedSupport withoutLambdaOverJsonList() {
            return new NestedSupport(
                    name,
                    selectable,
                    comparable,
                    jsonFromEnd,
                    false,
                    unnestPosition,
                    unnestCondition);
        }

        /** The engine has no position for the elements of a list made into rows. */
        public NestedSupport withoutUnnestPosition() {
            return new NestedSupport(
                    name,
                    selectable,
                    comparable,
                    jsonFromEnd,
                    lambdaOverJsonList,
                    false,
                    unnestCondition);
        }

        /** The join of an outer {@code unnest} takes no condition on the rows. */
        public NestedSupport withoutUnnestCondition() {
            return new NestedSupport(
                    name,
                    selectable,
                    comparable,
                    jsonFromEnd,
                    lambdaOverJsonList,
                    unnestPosition,
                    false);
        }
    }

    /**
     * @see NestedSupport
     */
    default NestedSupport nestedSupport() {
        return NestedSupport.full(getClass().getSimpleName());
    }

    /**
     * A duration's components with year, quarter and month folded into one MONTH step, the day and
     * clock components left as they are.
     *
     * <p>A duration is two quantities, not a list of units: a calendar amount in months, and a
     * day-and-clock amount. Only the first can clamp, and it clamps <em>once</em> — {@code 1y1mo}
     * is thirteen months, not a year followed by a month. The two cannot be merged because a month
     * has no fixed number of days, which is exactly the split {@code java.time} draws between
     * {@code Period} and {@code Duration}: {@code Period.of(1, 1, 0).toTotalMonths()} is 13, and
     * {@code LocalDate.of(2024, 2, 29).plus(Period.of(1, 1, 0))} is 2025-03-29 — where applying the
     * year and the month separately would clamp on February and land on 2025-03-28.
     *
     * <p>Dialects with a combined interval literal get this for free, because one interval carries
     * a single month count. Those that must chain one addition per component (MariaDB, SQL Server,
     * Trino) would otherwise clamp at every intermediate step and answer differently from the rest;
     * folding here keeps the semantics in one place instead of three.
     *
     * <p>Components arrive largest-unit-first ({@code DurationValidator} enforces it), so the
     * folded month step goes in front and the day/clock steps keep their order behind it.
     */
    static List<Duration.Component> calendarFolded(Duration duration) {
        int months = 0;
        List<Duration.Component> rest = new java.util.ArrayList<>();
        for (Duration.Component c : duration.getComponents()) {
            switch (c.unit()) {
                case YEAR -> months += c.value() * 12;
                case QUARTAL -> months += c.value() * 3;
                case MONTH -> months += c.value();
                default -> rest.add(c);
            }
        }
        if (months != 0) {
            rest.add(0, new Duration.Component(months, Duration.Unit.MONTH));
        }
        return rest;
    }

    default String durationLiteral(Duration duration) {
        return duration.getComponents().stream()
                .map(
                        c -> {
                            String unit =
                                    switch (c.unit()) {
                                        case MILLISECOND -> "MILLISECOND";
                                        case SECOND -> "SECOND";
                                        case MINUTE -> "MINUTE";
                                        case HOUR -> "HOUR";
                                        case DAY -> "DAY";
                                        case WEEK -> "WEEK";
                                        case MONTH -> "MONTH";
                                        case QUARTAL -> "QUARTER";
                                        case YEAR -> "YEAR";
                                    };
                            return "INTERVAL '" + c.value() + "' " + unit;
                        })
                .collect(Collectors.joining(" + "));
    }

    java.time.format.DateTimeFormatter PLAIN_TIMESTAMP =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                    .withLocale(java.util.Locale.ROOT);
    java.time.format.DateTimeFormatter PLAIN_TIMESTAMP_MS =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
                    .withLocale(java.util.Locale.ROOT);
    java.time.format.DateTimeFormatter PLAIN_TIME =
            java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
                    .withLocale(java.util.Locale.ROOT);
    java.time.format.DateTimeFormatter PLAIN_TIME_MS =
            java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
                    .withLocale(java.util.Locale.ROOT);

    /**
     * {@code yyyy-MM-dd HH:mm:ss}, with {@code .SSS} appended only when the value carries
     * milliseconds — the space-separated form nearly every engine wants for a timestamp literal.
     *
     * <p>Each dialect used to hold its own {@code ofPattern("yyyy-MM-dd HH:mm:ss")}, which has no
     * fractional part, so a literal written with milliseconds lost them on the way to SQL: {@code
     * "1996-12-31 17:00:00.500"} arrived as {@code TIMESTAMP '1996-12-31 17:00:00'}, half a second
     * early and without a word. The grammar admits them ({@code TIMESTAMP_STRING} ends in an
     * optional {@code '.' DIGIT DIGIT DIGIT}) and both mappers parse them, so the value was there
     * and only the rendering dropped it.
     *
     * <p>Exactly three digits or none, matching what the notation can express — never {@code .5},
     * which the lexer could not read back. Anything finer than a millisecond is not writable and is
     * truncated here.
     */
    static String plainTimestamp(LocalDateTime dateTime) {
        return dateTime.format(dateTime.getNano() != 0 ? PLAIN_TIMESTAMP_MS : PLAIN_TIMESTAMP);
    }

    /** {@code HH:mm:ss} with {@code .SSS} only when present — see {@link #plainTimestamp}. */
    static String plainTime(LocalTime time) {
        return time.format(time.getNano() != 0 ? PLAIN_TIME_MS : PLAIN_TIME);
    }

    /**
     * One combined verbose INTERVAL literal — {@code INTERVAL '1 year 2 month 3 day'} — for
     * dialects that accept all components in a single literal (DuckDB/Postgres use {@code " "},
     * Snowflake {@code ", "}). Weeks fold to days, quarters to months.
     */
    static String combinedInterval(Duration duration, String separator) {
        return combinedInterval(duration.getComponents(), separator);
    }

    /**
     * As above, from an explicit component list — for dialects that must fold the calendar units
     * first (see {@link #calendarFolded}). Not every engine reads a combined literal as one
     * quantity: DuckDB and PostgreSQL take {@code INTERVAL '1 year 1 month'} as thirteen months,
     * but Snowflake applies its comma-separated components one after another and therefore clamps
     * in between, which is measurable — {@code 2024-02-29 + 1y1mo} came back as 2025-03-28 there
     * and as 2025-03-29 everywhere else.
     */
    static String combinedInterval(List<Duration.Component> components, String separator) {
        String parts =
                components.stream()
                        .map(
                                c ->
                                        switch (c.unit()) {
                                            case YEAR -> c.value() + " year";
                                            case QUARTAL -> (c.value() * 3) + " month";
                                            case MONTH -> c.value() + " month";
                                            case WEEK -> (c.value() * 7) + " day";
                                            case DAY -> c.value() + " day";
                                            case HOUR -> c.value() + " hour";
                                            case MINUTE -> c.value() + " minute";
                                            case SECOND -> c.value() + " second";
                                            case MILLISECOND -> c.value() + " millisecond";
                                        })
                        .collect(Collectors.joining(separator));
        return "INTERVAL '" + parts + "'";
    }

    /**
     * Whether the database has {@code FULL OUTER JOIN}. MySQL and MariaDB do not; a query that
     * needs one is refused there instead of being emulated.
     */
    default boolean supportsFullJoin() {
        return true;
    }

    /**
     * SQL standard: INTERSECT binds tighter than UNION/EXCEPT. SQLite deviates — all compound
     * operators share one precedence level, associate left, and parenthesized compound operands are
     * a syntax error — so its renderer must emit left-deep chains flat instead of parenthesizing
     * lower-precedence children.
     */
    default boolean uniformSetOperatorPrecedence() {
        return false;
    }

    /**
     * A branch of a set operation that carries its own row limit, in the form the dialect accepts.
     * A trailing {@code FETCH FIRST n ROWS ONLY} (or {@code LIMIT}) binds to the whole compound,
     * not to the branch before the operator: {@code SELECT ... FETCH FIRST 5 ROWS ONLY UNION SELECT
     * ...} is a syntax error, and {@code A UNION B LIMIT 5} limits the union. The default is the
     * SQL form, the branch in parentheses; a dialect that does not accept a parenthesized operand
     * wraps it as a derived table instead. The result ends with a line separator, so the operator
     * that follows starts a line.
     */
    default String limitedSetOperand(String sql) {
        return "(" + SqlRenderer.NL + sql + ")" + SqlRenderer.NL;
    }

    /**
     * Final form of a text literal; {@code quoted} arrives already SQL-quoted ({@code 'x'}). SQL
     * Server prefixes non-ASCII literals with {@code N} — a bare {@code '...'} takes the session
     * database's (possibly single-byte) collation, which truncates or mis-counts on the way into
     * UTF-8 collated columns.
     */
    default String textLiteral(String quoted) {
        return quoted;
    }

    /**
     * The SQL for a {@code TRUE} or {@code FALSE} literal. ANSI has the keywords; an engine with no
     * boolean value (SQL Server's BIT, Oracle before 23ai, SQLite) writes 1 and 0. Against a column
     * stored as 0/1 or 'Y'/'N' the renderer does not ask: it writes the column's own encoding (see
     * {@code BooleanEncodings}).
     */
    default String booleanLiteral(boolean value) {
        return value ? "TRUE" : "FALSE";
    }

    /**
     * A boolean literal standing alone as a condition, {@code FILTER TRUE}: the literal run through
     * {@link #booleanPredicate}, which is how an engine that needs a comparison there gets one.
     */
    default String booleanLiteralPredicate(boolean value) {
        return booleanPredicate(booleanLiteral(value), TypeDescriptor.BOOLEAN);
    }

    /**
     * Whether this index answers "does the JSON value contain this", the question {@link
     * #jsonContainment} asks. An inverted index over a JSON column does (PostgreSQL's GIN); a btree
     * does not, and neither does any index on one key inside the column.
     *
     * <p>False by default, and false is always safe: it keeps the comparison of the extracted
     * value, which every dialect renders.
     */
    default boolean servesJsonContainment(ai.koryki.catalog.schema.Index index) {
        return false;
    }

    /**
     * The test that a JSON column holds all of these entries, written the way an index of this
     * dialect can answer it; null when the dialect has no such form.
     *
     * <p>Only the equivalent of a comparison {@code col ->> 'key' = 'value'} may be asked for, for
     * each entry, in a context where an unknown counts as false: see {@link JsonContainment}.
     *
     * @param columnSql the column, as the dialect writes it
     * @param entries key and text value, in the order the query had them
     */
    default String jsonContainment(String columnSql, java.util.Map<String, String> entries) {
        return null;
    }

    /**
     * The word for a set operation of KQL. {@code MINUS} is {@code EXCEPT} in the SQL standard and
     * in every database but Oracle.
     */
    default String mapSetOperator(String operator) {
        return "MINUS".equals(operator) ? "EXCEPT" : operator;
    }

    default String recursive(boolean recursive) {
        return recursive ? "RECURSIVE " : "";
    }

    /** Text inserted right after the GROUP BY keyword when ROLLUP is requested. */
    default String rollupPrefix() {
        return " ROLLUP (";
    }

    /** Text appended after the grouping columns when ROLLUP is requested. */
    default String rollupSuffix() {
        return ")";
    }

    /**
     * Renders the row-limit clause (a full line incl. indentation and line separator). Default is
     * ANSI {@code FETCH FIRST n ROWS ONLY}; {@code hasOrderBy} lets dialects that require an ORDER
     * BY for paging (e.g. T-SQL OFFSET/FETCH) react accordingly.
     */
    default String limitClause(int limit, boolean hasOrderBy, int indent) {
        return Identifier.indent(indent) + "FETCH FIRST " + limit + " ROWS ONLY" + SqlRenderer.NL;
    }

    /**
     * Renders a column type for DDL (CREATE TABLE) — the write-side dual of {@link
     * TypeDescriptorParser}.
     *
     * <p>The default echoes the parsed physical type verbatim (a faithful round-trip for the same
     * dialect). Dialects override to map a canonical {@link TypeDescriptor} (family +
     * precision/scale + encoding) onto their own physical type — e.g. TEXT-&gt;VARCHAR2 (Oracle),
     * BOOLEAN-&gt;BIT and TIMESTAMP-&gt;DATETIME2 (T-SQL), or the TIME_SECONDS_FROM_MIDNIGHT
     * encoding -&gt; INTEGER.
     */
    default String renderType(TypeDescriptor type) {
        return type.getPhysicalTypeName();
    }

    default String renderFunction(SqlSelectRenderer renderer, Function function, int indent) {
        return null;
    }

    /**
     * A lambda argument: its parameters, already renamed, and its body as SQL. Refused by default,
     * like {@link #selection}.
     */
    default String lambda(List<String> parameters, String body) {
        throw new KorykiaiException(getClass().getSimpleName() + " cannot render lambdas yet");
    }

    /**
     * A JSON value as the scalar it holds, for a cast or a function that wants a number or a text:
     * a JSON string without its quotes, a number as a number, null as NULL. What a JSON object or
     * list gives is the dialect's: its JSON text, or NULL where the database has no scalar form of
     * it. Refused by default, like {@link #selection}.
     */
    default String jsonScalar(String json) {
        throw new KorykiaiException(
                getClass().getSimpleName() + " cannot read a JSON value as a scalar yet");
    }

    /**
     * The same for a selection from JSON: a dialect that has an operator or a function that fetches
     * the scalar at a path in one step answers with that, instead of the JSON at the path made
     * scalar afterwards.
     */
    default String selectionScalar(
            String base, TypeDescriptor baseType, List<ai.koryki.iql.query.Selector> steps) {
        return jsonScalar(selection(base, baseType, steps));
    }

    /**
     * The same, told which function reads the scalar ({@code to_double}, {@code to_decimal} ..., or
     * null where that is not known), for a dialect whose way of fetching it depends on what it is
     * wanted as. The default ignores it.
     */
    default String selectionScalar(
            String base,
            TypeDescriptor baseType,
            List<ai.koryki.iql.query.Selector> steps,
            String reader) {
        return selectionScalar(base, baseType, steps);
    }

    /**
     * {@link #jsonScalar(String)}, told which function reads the scalar; the default ignores it.
     */
    default String jsonScalar(String json, String reader) {
        return jsonScalar(json);
    }

    /**
     * A JSON array whose elements the catalog declares as scalars, as the dialect's list of {@code
     * element}: {@code t.doc@a@b} where {@code .a.b[]} is INTEGER. The default leaves the JSON as
     * it is, which is right for a dialect without lists; it has no list functions to apply to it.
     *
     * @param json the SQL of the JSON array
     * @param element the declared type of its elements, a scalar
     */
    default String jsonList(String json, TypeDescriptor element) {
        return json;
    }

    /**
     * A boolean read out of JSON, from the scalar a path gave ({@link #jsonScalar}): JSON {@code
     * true} and {@code false} arrive as the texts {@code 'true'} and {@code 'false'} on most
     * engines and as 1 and 0 on SQLite. Not {@code to_boolean}, which reads a number and calls
     * everything but zero true.
     */
    default String jsonBoolean(String scalar) {
        return "CAST(" + scalar + " AS BOOLEAN)";
    }

    /**
     * The SQL name of the scalar types a catalog may declare inside JSON, for a cast: BOOLEAN,
     * INTEGER, FLOAT, DECIMAL and TEXT. ANSI spelling; a dialect with other names overrides.
     */
    default String declaredScalarType(TypeDescriptor type) {
        CoreTypeFamily family = (CoreTypeFamily) type.getTypeFamily();
        return switch (family) {
            case BOOLEAN -> "BOOLEAN";
            case INTEGER -> "INTEGER";
            case FLOAT -> "DOUBLE";
            case DECIMAL -> "DECIMAL(38, 10)";
            case TEXT -> "VARCHAR";
            default ->
                    throw new KorykiaiException(
                            getClass().getSimpleName()
                                    + " has no cast to "
                                    + type.portable()
                                    + " inside JSON");
        };
    }

    /**
     * A list made into rows, as a join, from the keyword on: one row for each element, named {@code
     * alias}, with the columns {@link #unnestColumn} reads. Refused by default, like {@link
     * #selection}.
     *
     * @param outer whether the row it comes from is kept when the list has no element
     * @param list the SQL of the list, which may name the sources to the left (the join is lateral)
     * @param element the type of an element: a struct whose fields are the columns, or the one
     *     column {@code value}
     * @param alias the alias of the rows, as it is written in the SQL
     * @param ordinal whether the position in the list is wanted: it costs on some engines, and is
     *     asked for only where the query reads it
     * @param condition a condition on the rows that belongs to the join, which is the one of an
     *     outer join (it must not drop the parent), or null
     */
    default String unnestJoin(
            boolean outer,
            String list,
            TypeDescriptor element,
            String alias,
            boolean ordinal,
            String condition) {
        throw new KorykiaiException(
                getClass().getSimpleName() + " cannot make a list into rows yet");
    }

    /**
     * A column of the rows of a list made into rows: a field of the element, {@code value} for an
     * element that is no struct, or {@code ordinal}.
     *
     * @param alias the alias of the rows, as it is written in the SQL
     * @param column the column as the rows spell it
     */
    default String unnestColumn(String alias, TypeDescriptor element, String column) {
        throw new KorykiaiException(
                getClass().getSimpleName() + " cannot make a list into rows yet");
    }

    /**
     * A selector chain on a nested value: {@code base@1@name}. Handed over whole, because a dialect
     * may fold it (a JSON path takes every step in one string) and because what a step means
     * depends on the type it meets, which {@link ai.koryki.iql.typing.Selectors#step} follows.
     *
     * <p>Positions arrive 1-based and may be negative (from the end); a dialect whose collections
     * count differently adjusts. A dialect that cannot express a step says so here rather than
     * rendering something close: the default refuses every selector.
     *
     * @param base the SQL of the value selected from
     * @param baseType its type, an ARRAY, STRUCT, MAP or JSON
     * @param steps at least one, already checked against the type
     */
    default String selection(
            String base, TypeDescriptor baseType, List<ai.koryki.iql.query.Selector> steps) {
        throw new KorykiaiException(
                getClass().getSimpleName()
                        + " cannot render selectors on "
                        + baseType.portable()
                        + " yet");
    }

    default String renderEncodedArithmetic(
            SqlSelectRenderer renderer,
            String operator,
            Expression left,
            TypeDescriptor leftType,
            Expression right,
            TypeDescriptor rightType,
            int indent) {
        return renderEncodedArithmetic(
                renderer,
                operator,
                renderer.toSql(left, indent),
                leftType,
                right,
                rightType,
                indent);
    }

    /**
     * SQL converting a wall-clock(zone) column from its declared storage zone to the model zone
     * (docs/TEMPORAL.md). Applied at <em>every</em> reference to such a column — bare, in
     * arithmetic, in a comparison — so the value is a model-zone wall-clock value before any
     * operation. The conversion must precede arithmetic: a stored wall-clock value is naive/local,
     * so add-then-convert would be wrong across a DST transition (a clock unit must not absorb the
     * offset shift).
     *
     * <p>It is {@link #shiftWallClock} from the declared zone to the model zone, so the hour that a
     * DST change repeats is read the same way on every dialect. A dialect without named-zone
     * conversion rejects, through {@link #zoneShiftTimestamp}; wall-clock columns therefore appear
     * only in fixtures that {@code ignore} such dialects (SQLite, which has no time-zone database
     * at all, rejects them earlier, in its validator). See docs/TEMPORAL.md.
     */
    default String wallClockToModelZone(
            String columnSql, WallClockEncoding enc, java.time.ZoneId modelZone) {
        return shiftWallClock(columnSql, enc.getZone(), modelZone);
    }

    /**
     * A DATE as the TIMESTAMP at its midnight, the promotion the comparison rules use
     * (docs/TEMPORAL.md, "Comparisons"). A zone function has to be given a wall-clock, and engines
     * read a bare date differently: PostgreSQL makes it a {@code timestamptz} in the session zone
     * first, which turns {@code to_utc} into {@code at_zone}.
     */
    default String dateToTimestamp(String dateSql) {
        return "CAST(" + dateSql + " AS TIMESTAMP)";
    }

    /** {@code zone} as the SQL literal the zone-conversion functions of this dialect take. */
    default String zoneNameSql(java.time.ZoneId zone) {
        return "'" + zone.getId() + "'";
    }

    /**
     * A naive TIMESTAMP moved by whole {@code hours} (negative: back), as the dialect writes
     * timestamp arithmetic. Only {@link #shiftWallClock} uses it.
     */
    default String timestampPlusHours(String timestampSql, int hours) {
        return "("
                + timestampSql
                + (hours < 0 ? " - " : " + ")
                + "INTERVAL '"
                + Math.abs(hours)
                + " hour')";
    }

    /**
     * A naive TIMESTAMP moved by {@code minutes} (negative: back): whole hours as {@link
     * #timestampPlusHours}, anything else (Lord Howe Island's change is 30 minutes) as {@link
     * #timestampPlusPartialHour}.
     */
    default String timestampPlusMinutes(String timestampSql, int minutes) {
        return minutes % 60 == 0
                ? timestampPlusHours(timestampSql, minutes / 60)
                : timestampPlusPartialHour(timestampSql, minutes);
    }

    /** A timestamp moved by a number of minutes that is not a whole number of hours. */
    default String timestampPlusPartialHour(String timestampSql, int minutes) {
        return "("
                + timestampSql
                + (minutes < 0 ? " - " : " + ")
                + "INTERVAL '"
                + Math.abs(minutes)
                + " minute')";
    }

    /**
     * How long the clocks of {@code zone} repeat a stretch of time when they go back, in minutes:
     * the largest fall-back among its recurring rules, or 0 for a zone that never goes back (no
     * daylight saving time, or one whose rules only put the clocks forward).
     */
    static int repeatedMinutes(java.time.ZoneId zone) {
        int minutes = 0;
        for (java.time.zone.ZoneOffsetTransitionRule rule : zone.getRules().getTransitionRules()) {
            int back =
                    (rule.getOffsetBefore().getTotalSeconds()
                                    - rule.getOffsetAfter().getTotalSeconds())
                            / 60;
            minutes = Math.max(minutes, back);
        }
        return minutes;
    }

    /**
     * A wall-clock value in zone {@code from} → the wall-clock of the same instant in zone {@code
     * to}, with one rule for the hour a DST change repeats.
     *
     * <p>A wall-clock value that occurs twice (01:30 on the night the clocks go back) names two
     * instants, an hour apart, and engines pick one for themselves: measured, DuckDB, PostgreSQL
     * and Oracle take the later (standard time), MariaDB the earlier, Trino either, by zone. So the
     * value is read as its <em>first</em> occurrence, the daylight-saving side, as {@code
     * java.time} reads it ({@code LocalDateTime.atZone}): the native conversion is made, and when
     * the instant one repeated stretch before it (an hour, or 30 minutes on Lord Howe Island, from
     * the zone's own rules) has the same wall-clock in {@code from}, that earlier instant is taken.
     * A value that occurs once is unaffected. Only zones that go back pay for the check.
     *
     * <p>A wall-clock value that does not occur at all (02:30 on the night the clocks go forward)
     * is not data any zone-aware system writes, and stays the engine's own reading: DuckDB,
     * PostgreSQL and Trino move it forward by the length of the gap, MariaDB to the instant of the
     * change, Oracle refuses it ({@code ORA-01878}).
     */
    default String shiftWallClock(String valueSql, java.time.ZoneId from, java.time.ZoneId to) {
        return shiftWallClock(valueSql, from, zoneNameSql(from), zoneNameSql(to), isUtc(to));
    }

    /** {@link #shiftWallClock(String, ZoneId, ZoneId)} for zones that are already SQL literals. */
    default String shiftWallClock(String valueSql, String fromZoneSql, String toZoneSql) {
        java.time.ZoneId to = zoneOfLiteral(toZoneSql);
        return shiftWallClock(
                valueSql,
                zoneOfLiteral(fromZoneSql),
                fromZoneSql,
                toZoneSql,
                to != null && isUtc(to));
    }

    /**
     * How far the clocks of {@code zone} jump forward when they go forward, in minutes: the largest
     * spring-forward among its recurring rules, or 0 for a zone that never does.
     */
    static int skippedMinutes(java.time.ZoneId zone) {
        int minutes = 0;
        for (java.time.zone.ZoneOffsetTransitionRule rule : zone.getRules().getTransitionRules()) {
            int forward =
                    (rule.getOffsetAfter().getTotalSeconds()
                                    - rule.getOffsetBefore().getTotalSeconds())
                            / 60;
            minutes = Math.max(minutes, forward);
        }
        return minutes;
    }

    /**
     * A wall-clock value in zone {@code from} → the naive UTC timestamp of its instant, for a zone
     * that skips time when the clocks go forward. A value in the skipped stretch (02:30 on the
     * night New York goes from 02:00 to 03:00) is no instant; it is read as {@code java.time} reads
     * it ({@code LocalDateTime.atZone}): shifted forward by the length of the skip, so 02:30 is
     * 03:30 daylight time. DuckDB, PostgreSQL, SQL Server, Snowflake and Trino do that natively,
     * which is why the default is the native conversion; MariaDB (the instant of the change) and
     * Oracle (an error) override it.
     *
     * @param zone the zone, or {@code null} when only its SQL literal is known
     */
    default String wallClockToUtc(
            String valueSql, java.time.ZoneId zone, String fromSql, String utcSql) {
        return zoneShiftTimestamp(valueSql, fromSql, utcSql);
    }

    /**
     * Whether {@link #wallClockToUtc} already reads the repeated hour as its first occurrence, so
     * that {@link #shiftWallClock} need not check for it again. A dialect says yes when it finds
     * the instant itself (Oracle), or when the engine's own conversion takes the first occurrence
     * in every zone, measured, Lord Howe's half hour included (MariaDB). The check costs two more
     * copies of the conversion, and of the value, in the generated SQL.
     */
    default boolean wallClockToUtcReadsRepeatedHourFirst() {
        return false;
    }

    private String shiftWallClock(
            String valueSql, java.time.ZoneId from, String fromSql, String toSql, boolean toUtc) {
        int repeated = from == null ? 0 : repeatedMinutes(from);
        int skipped = from == null ? 0 : skippedMinutes(from);
        if (repeated == 0 && skipped == 0) {
            return zoneShiftTimestamp(valueSql, fromSql, toSql);
        }
        String utcSql = zoneNameSql(java.time.ZoneId.of("UTC"));
        String utc = wallClockToUtc(valueSql, from, fromSql, utcSql);
        if (repeated == 0 || wallClockToUtcReadsRepeatedHourFirst()) {
            return toUtc ? utc : zoneShiftTimestamp(utc, utcSql, toSql);
        }
        String earlier = timestampPlusMinutes(utc, -repeated);
        String chosen =
                "(CASE WHEN "
                        + zoneShiftTimestamp(earlier, utcSql, fromSql)
                        + " = "
                        + atomic(valueSql)
                        + " THEN "
                        + earlier
                        + " ELSE "
                        + utc
                        + " END)";
        return toUtc ? chosen : zoneShiftTimestamp(chosen, utcSql, toSql);
    }

    /** The zone a quoted literal such as {@code 'Europe/Berlin'} names, or {@code null}. */
    private static java.time.ZoneId zoneOfLiteral(String sql) {
        if (sql.length() < 3 || sql.charAt(0) != '\'' || sql.charAt(sql.length() - 1) != '\'') {
            return null;
        }
        try {
            return java.time.ZoneId.of(sql.substring(1, sql.length() - 1));
        } catch (java.time.DateTimeException notAZone) {
            return null;
        }
    }

    /**
     * SQL shifting a TIMESTAMP value — read as a wall-clock in {@code fromZoneSql} — to its
     * wall-clock in {@code toZoneSql} (both already SQL-quoted, e.g. {@code 'UTC'}). Backs the
     * explicit {@code at_zone()} / {@code to_utc()} functions (docs/TEMPORAL.md). The default
     * rejects — a dialect without named-zone conversion does not support explicit zone crossing
     * (the same engines that reject wall-clock(zone)).
     */
    default String zoneShiftTimestamp(String valueSql, String fromZoneSql, String toZoneSql) {
        throw new ai.koryki.antlr.KorykiaiException(
                "explicit zone conversion (at_zone / to_utc) is not supported by this dialect");
    }

    /**
     * The ANSI {@code AT TIME ZONE} two-step shift, shared by DuckDB and PostgreSQL. The value is
     * parenthesized unless it is atomic: {@code AT TIME ZONE} binds tighter than {@code +}, so an
     * unparenthesized {@code a + INTERVAL '1' HOUR AT TIME ZONE ...} shifts only the interval.
     */
    static String atTimeZoneShift(String valueSql, String fromZoneSql, String toZoneSql) {
        return "(("
                + atomic(valueSql)
                + " AT TIME ZONE "
                + fromZoneSql
                + ") AT TIME ZONE "
                + toZoneSql
                + ")";
    }

    /**
     * {@code sql}, parenthesized unless it is already one operand: an identifier, a literal, a
     * function call or something already wrapped in parentheses. A top-level space (outside quotes
     * and parentheses) is the sign of an operator expression, which a postfix operator such as
     * {@code AT TIME ZONE} would otherwise bind to only partly.
     */
    static String atomic(String sql) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"' || c == '`') {
                quote = c;
            } else if (c == '(' || c == '[') {
                depth++;
            } else if (c == ')' || c == ']') {
                depth--;
            } else if (depth == 0 && Character.isWhitespace(c)) {
                return "(" + sql + ")";
            }
        }
        return sql;
    }

    /** Whether {@code zone} is UTC (or a fixed zero offset), the model zone every default uses. */
    static boolean isUtc(java.time.ZoneId zone) {
        return zone.normalized().equals(java.time.ZoneOffset.UTC);
    }

    /**
     * Rejects a model zone this dialect cannot honour. The default accepts any zone; SQLite, which
     * ships no time-zone database, accepts UTC only. Called when a renderer or database is built,
     * so the failure is at configuration time and not in the middle of a query.
     */
    default void checkModelZone(java.time.ZoneId zone) {}

    /**
     * The engine's own expression for the current point in time — a zone-aware value ({@code
     * CURRENT_TIMESTAMP}, {@code statement_timestamp()}, {@code SYSDATETIMEOFFSET()}, ...), not yet
     * a wall-clock. {@code statementFixed} asks for the value that is constant over one statement
     * ({@code now}); {@code false} asks for the clock read at the moment of the call ({@code
     * clock_now}), which only some engines distinguish.
     */
    default String currentInstant(boolean statementFixed) {
        return "CURRENT_TIMESTAMP";
    }

    /**
     * A zone-aware instant expression → the naive TIMESTAMP showing that instant's wall-clock in
     * {@code zone}. This is the one primitive the model-zone semantics are built from: {@code
     * now()} and {@code today()} are the current instant read through it, and an {@code INSTANT} or
     * {@code EPOCH} value is brought to the model zone through it before a calendar operation. The
     * result carries no zone, so it reads back identically whatever the JVM or session zone is.
     *
     * <p>The default rejects: a dialect without named-zone conversion cannot honour a model zone
     * other than the one its engine already runs in.
     */
    default String instantToWallClock(String instantSql, java.time.ZoneId zone) {
        throw new ai.koryki.antlr.KorykiaiException(
                "converting an instant to a wall-clock in zone "
                        + zone.getId()
                        + " is not supported by this dialect");
    }

    /**
     * A model-zone wall-clock TIMESTAMP → the point in time it denotes, for a comparison with an
     * {@code INSTANT} column that is not against a literal ({@code c.ts < now()}, {@code c.ts >=
     * today() + 9h}). The default leaves it alone, which is right for every engine whose session
     * zone is the model zone: it coerces the naive value to the instant with that zone. An engine
     * without a session zone (SQL Server, where a naive value becomes an offset value at {@code
     * +00:00}) says the zone here, or the comparison is wrong by the zone's offset.
     */
    default String wallClockToInstant(String wallClockSql, java.time.ZoneId modelZone) {
        return wallClockSql;
    }

    /**
     * The current date <em>in the model zone</em> — the day {@code today()} is. Built from {@link
     * #instantToWallClock} so it follows the model zone and not the zone of whatever session
     * happens to run the query; engines whose date type carries a time of day override.
     */
    default String currentDate(java.time.ZoneId zone) {
        return "CAST(" + instantToWallClock(currentInstant(true), zone) + " AS DATE)";
    }

    default String renderEncodedArithmetic(
            SqlSelectRenderer renderer,
            String operator,
            String leftSql,
            TypeDescriptor leftType,
            Expression right,
            TypeDescriptor rightType,
            int indent) {
        String diff =
                renderTemporalDiff(renderer, operator, leftSql, leftType, right, rightType, indent);
        if (diff != null) {
            return diff;
        }
        return TimeEncodings.secondsArithmetic(renderer, leftSql, leftType, operator, right, indent)
                .orElseGet(
                        () ->
                                materializeTemporalLeft(leftSql, leftType, renderer.getModelZone())
                                        + " "
                                        + operator
                                        + " "
                                        + parenthesizeDuration(renderer, operator, right, indent));
    }

    /**
     * Materialize an integer-encoded temporal column to a real DATE/TIMESTAMP before a duration is
     * applied: a {@code DATE_FROM_EPOCH_DAY} becomes a DATE, an {@code EPOCH:<unit>} timestamp
     * becomes a TIMESTAMP (via {@link #epochToTimestamp}). Other columns pass through unchanged.
     * Dialects that override {@link #renderEncodedArithmetic} call this (or their own equivalent)
     * for the same reason.
     */
    default String materializeTemporalLeft(
            String leftSql, TypeDescriptor leftType, java.time.ZoneId modelZone) {
        if (leftType != null
                && CoreTypeEncoding.DATE_FROM_EPOCH_DAY.equals(leftType.getTypeEncoding())) {
            return "(DATE '1970-01-01' + " + leftSql + ")";
        }
        return materializeInstantLeft(leftSql, leftType, modelZone);
    }

    /**
     * Materialize an {@code INSTANT} or {@code EPOCH:<unit>} timestamp column to the model-zone
     * TIMESTAMP it denotes, before a duration is applied (else pass through). Calendar arithmetic
     * on a point in time is arithmetic on its wall-clock in the model zone — {@code + 1d} is the
     * same time of day on the next date there — and the result is a plain TIMESTAMP, which is what
     * its type says. The dialects that override {@link #renderEncodedArithmetic} call this for the
     * instant case; they keep their own DATE_FROM_EPOCH_DAY handling.
     */
    default String materializeInstantLeft(
            String leftSql, TypeDescriptor leftType, java.time.ZoneId modelZone) {
        if (leftType != null && leftType.getTypeEncoding() instanceof EpochTypeEncoding e) {
            return epochToWallClock(leftSql, e.getUnit(), modelZone);
        }
        if (leftType != null && CoreTypeEncoding.INSTANT.equals(leftType.getTypeEncoding())) {
            return instantToWallClock(leftSql, modelZone);
        }
        return leftSql;
    }

    /**
     * An epoch count (in {@code unit}) → the naive TIMESTAMP showing that instant's wall-clock in
     * the model zone. {@link #epochToTimestamp} yields the UTC wall-clock; for any other model zone
     * that is shifted into the zone, so {@code epoch + 1d}, {@code date(epoch)} and the rest are
     * calendar operations in the model zone, as they are for an {@code INSTANT} column.
     */
    default String epochToWallClock(
            String expr, java.time.temporal.ChronoUnit unit, java.time.ZoneId zone) {
        String utc = epochToTimestamp(expr, unit);
        return isUtc(zone) ? utc : zoneShiftTimestamp(utc, "'UTC'", "'" + zone.getId() + "'");
    }

    /**
     * Inverse of {@link #timestampToEpochSeconds}: an epoch count (in {@code unit}) → a TIMESTAMP,
     * so an EPOCH-encoded column can be shifted by a duration. Default is DuckDB {@code
     * make_timestamp} (microseconds); dialects without it override.
     */
    default String epochToTimestamp(String expr, java.time.temporal.ChronoUnit unit) {
        String micros =
                switch (unit) {
                    case MILLIS -> "(" + expr + " * 1000)";
                    case MICROS -> expr;
                    case NANOS -> "(" + expr + " / 1000)";
                    default -> "(" + expr + " * 1000000)"; // SECONDS
                };
        return "make_timestamp(" + micros + ")";
    }

    /**
     * An epoch count in {@code unit} → an integer-seconds expression — a helper for the
     * seconds-based {@link #epochToTimestamp} overrides (whole-second epochs; sub-second is not
     * preserved).
     */
    static String secondsFromEpoch(String expr, java.time.temporal.ChronoUnit unit) {
        return switch (unit) {
            case MILLIS -> "(" + expr + " / 1000)";
            case MICROS -> "(" + expr + " / 1000000)";
            case NANOS -> "(" + expr + " / 1000000000)";
            default -> expr; // SECONDS
        };
    }

    /**
     * TIMESTAMP − TIMESTAMP → the exact elapsed span as integer epoch-seconds (decoded as a fixed
     * INTERVAL:SECONDS, so a span over 24h renders 50:00:00, never calendar days); {@code null}
     * when the operands are not a timestamp difference. Each side reduces to epoch-seconds per its
     * own encoding, which also reconciles mixed encodings: the same instant stored as INSTANT,
     * EPOCH:SECONDS or EPOCH:MILLIS yields the same seconds, so their difference is zero.
     *
     * <p>Shared so the semantics stay uniform across dialects: dialects that override {@link
     * #renderEncodedArithmetic} call this first, and only vary {@link #epochSeconds}.
     */
    default String renderTemporalDiff(
            SqlSelectRenderer renderer,
            String operator,
            String leftSql,
            TypeDescriptor leftType,
            Expression right,
            TypeDescriptor rightType,
            int indent) {
        if (!"-".equals(operator)) {
            return null;
        }
        if (isTimestamp(leftType) && isTimestamp(rightType)) {
            // Two points in time differ by the time that elapsed between them, in any zone: the
            // model zone only matters where an operand is a wall-clock, which has no instant of
            // its own to subtract. Read through the model zone, two instants either side of a DST
            // change would differ by the wall-clock difference instead, an hour off.
            java.time.ZoneId zone =
                    isPointInTime(leftType) && isPointInTime(rightType)
                            ? java.time.ZoneOffset.UTC
                            : renderer.getModelZone();
            return epochSeconds(leftSql, leftType, zone)
                    + " - "
                    + epochSeconds(renderer.toSql(right, indent), rightType, zone);
        }
        if (isDate(leftType) && isDate(rightType)) {
            return dateDiffDays(
                    materializeTemporalLeft(leftSql, leftType, renderer.getModelZone()),
                    materializeTemporalLeft(
                            renderer.toSql(right, indent), rightType, renderer.getModelZone()));
        }
        return null;
    }

    /**
     * Numeric division, where two things need normalising before the engines agree.
     *
     * <p><b>Integer division.</b> {@code ReturnTypes.DECIMAL_DIVIDE} says the result is decimal,
     * and measured, {@code 7 / 2} honoured that on Oracle, MariaDB and DuckDB but truncated to
     * {@code 3} on PostgreSQL, SQL Server, Trino and SQLite. The dividend is therefore cast when
     * <em>both</em> operands are integers — an already-decimal operand needs nothing, so the cast
     * stays out of the SQL in the common case.
     *
     * <p><b>Division by zero.</b> Left alone the engines answer three different ways: an error on
     * PostgreSQL, SQL Server, Oracle and Trino, NULL on MariaDB and SQLite, and {@code Infinity} on
     * DuckDB. A {@code NULLIF(divisor, 0)} makes it NULL everywhere (measured on all seven
     * reachable engines, and it composes into SUM). The guard is skipped when the divisor is a
     * non-zero literal, where it could not fire; a literal {@code / 0} never reaches rendering
     * because {@code FunctionValidator} rejects it outright.
     */
    default String renderDivision(
            String leftSql,
            TypeDescriptor leftType,
            String rightSql,
            TypeDescriptor rightType,
            boolean guardZero) {
        String dividend =
                isInteger(leftType) && isInteger(rightType) ? castToDecimal(leftSql) : leftSql;
        return dividend + " / " + divisor(rightSql, guardZero);
    }

    /** The divisor of a division, guarded against zero unless it is a non-zero literal. */
    default String divisor(String rightSql, boolean guardZero) {
        return guardZero ? "NULLIF(" + rightSql + ", 0)" : rightSql;
    }

    /**
     * Cast an integer dividend so that division yields a decimal rather than truncating. The
     * default is a no-op, for the engines whose {@code /} already promotes; the four that truncate
     * override.
     */
    default String castToDecimal(String sql) {
        return sql;
    }

    private static boolean isInteger(TypeDescriptor t) {
        return t != null && CoreTypeFamily.INTEGER.equals(t.getTypeFamily());
    }

    /**
     * DATE − DATE as a count of whole days — {@code left - right}, the one reading docs/TEMPORAL.md
     * allows ("differences come out in whole days ... never in months or years").
     *
     * <p>Plain subtraction is right on PostgreSQL, Oracle and DuckDB and wrong elsewhere, which is
     * why this is a hook rather than inline SQL. Measured over the 809 shipped northwind orders,
     * the bare operator was wrong on 238 rows on MariaDB — {@code DATE - DATE} there is numeric
     * yyyymmdd subtraction, so it agrees within a month and drifts across one — and on all 809 on
     * SQLite, where a TEXT date coerces to its leading integer and every difference collapses to 0.
     * Both failed silently; neither engine raises anything.
     */
    default String dateDiffDays(String leftSql, String rightSql) {
        return leftSql + " - " + rightSql;
    }

    private static boolean isTimestamp(TypeDescriptor t) {
        return t != null && CoreTypeFamily.TIMESTAMP.equals(t.getTypeFamily());
    }

    private static boolean isDate(TypeDescriptor t) {
        return t != null && CoreTypeFamily.DATE.equals(t.getTypeFamily());
    }

    /**
     * Reduce a TIMESTAMP-family expression to integer seconds, so that a difference is the same
     * whatever form each operand is stored in: an EPOCH:SECONDS column is already seconds,
     * EPOCH:MILLIS is divided by 1000, and an INSTANT / naive TIMESTAMP goes through {@code
     * EXTRACT(EPOCH ...)}. Dialects without {@code EXTRACT(EPOCH ...)} override the timestamp
     * branch via {@link #timestampToEpochSeconds}.
     *
     * <p>The seconds are those of the model-zone <em>wall-clock</em> (docs/TEMPORAL.md: the algebra
     * has no zone, so {@code −} is the difference of two wall-clock values). In a UTC model zone
     * the wall-clock and the instant coincide and the stored value is used as it is. In any other
     * zone an {@code INSTANT} or {@code EPOCH} operand is first brought to its model-zone
     * wall-clock, so that it and a naive operand ({@code now()}, a model-zone column) are measured
     * on the same clock — mixing the two would otherwise be wrong by the zone's offset.
     */
    default String epochSeconds(String expr, TypeDescriptor type, java.time.ZoneId modelZone) {
        var enc = type != null ? type.getTypeEncoding() : null;
        if (enc instanceof EpochTypeEncoding e) {
            if (!isUtc(modelZone)) {
                return timestampToEpochSeconds(
                        epochToWallClock(expr, e.getUnit(), modelZone), false);
            }
            return switch (e.getUnit()) {
                case MILLIS -> "(" + expr + " / 1000)";
                case MICROS -> "(" + expr + " / 1000000)";
                case NANOS -> "(" + expr + " / 1000000000)";
                default -> expr; // SECONDS: already epoch-seconds
            };
        }
        if (isInstant(enc)) {
            return isUtc(modelZone)
                    ? timestampToEpochSeconds(unwrapOuterParens(expr), true)
                    : timestampToEpochSeconds(instantToWallClock(expr, modelZone), false);
        }
        return timestampToEpochSeconds(unwrapOuterParens(expr), false);
    }

    // Strip one matching outer layer of parentheses so that function-call wrappers
    // (UNIX_TIMESTAMP, EXTRACT EPOCH) don't produce double parens around already-
    // parenthesized KQL sub-expressions like (c.ts - 3h20min30s).
    private static String unwrapOuterParens(String expr) {
        if (expr.length() < 2 || expr.charAt(0) != '(') return expr;
        int depth = 0;
        for (int i = 0; i < expr.length(); i++) {
            if (expr.charAt(i) == '(') depth++;
            else if (expr.charAt(i) == ')' && --depth == 0) {
                return i == expr.length() - 1 ? expr.substring(1, expr.length() - 1) : expr;
            }
        }
        return expr;
    }

    private static boolean isInstant(TypeEncoding enc) {
        return CoreTypeEncoding.INSTANT.equals(enc);
    }

    /** An {@code INSTANT} or an {@code EPOCH} count: a value that names a point in time. */
    private static boolean isPointInTime(TypeDescriptor type) {
        return type != null
                && (isInstant(type.getTypeEncoding())
                        || type.getTypeEncoding() instanceof EpochTypeEncoding);
    }

    /**
     * A real timestamp/datetime expression → integer epoch-seconds. {@code instant} is {@code true}
     * for a zone-aware (INSTANT) operand and {@code false} for a wall-clock TIMESTAMP; dialects
     * whose epoch conversion differs for the two (e.g. an offset/text suffix needing normalization)
     * use the flag. Default is the SQL-standard {@code EXTRACT(EPOCH ...)} (duckdb/postgres);
     * others override.
     */
    default String timestampToEpochSeconds(String expr, boolean instant) {
        String wrapped = expr.startsWith("(") ? expr : "(" + expr + ")";
        return "CAST(EXTRACT(EPOCH FROM " + wrapped + ") AS BIGINT)";
    }

    /**
     * Combine two numeric expressions into the {@code "a;b"} text pair that {@code
     * calendar_distance} emits (decoded to a calendar Interval in Java). Default uses ANSI {@code
     * ||} + CAST; dialects whose concatenation or integer-to-text cast differ (MySQL/T-SQL {@code
     * CONCAT}, Oracle {@code TO_CHAR}) override.
     */
    default String pairText(String a, String b) {
        return "(CAST(" + a + " AS VARCHAR) || ';' || CAST(" + b + " AS VARCHAR))";
    }

    /**
     * Subtracting a multi-component duration must parenthesize it so the {@code -} negates the
     * whole amount, not just the first term ({@code d - (a + b)}, not {@code d - a + b}). A single
     * component or addition needs no parens.
     */
    private static String parenthesizeDuration(
            SqlSelectRenderer renderer, String operator, Expression right, int indent) {
        String sql = renderer.toSql(right, indent);
        // Only an additive sum (e.g. a dialect that renders to_days(1) + to_hours(1)) needs
        // wrapping;
        // a single native INTERVAL literal is already atomic.
        boolean additiveSum = right.getDuration() != null && sql.contains(" + ");
        return "-".equals(operator) && additiveSum ? "(" + sql + ")" : sql;
    }

    /**
     * Render a TIME-encoded column as integer seconds-of-day, for TIME ± duration arithmetic
     * (computed in the seconds domain, then floor-mod-decoded to a LocalTime at the read boundary,
     * which is how midnight wraps). Only the {@link TimeEncodings#secondsConvertible convertible}
     * encodings reach here.
     *
     * <p>The default handles {@code TIME_FROM_INTEGER} (HHMMSS packed integer) and {@code
     * TIME_FROM_STRING} ('HH:MM:SS' text) with portable {@code CAST}/{@code MOD}/{@code EXTRACT}; a
     * seconds-from-midnight column is already the seconds value. Dialects whose integer division,
     * modulo or time-cast differ (e.g. no {@code EXTRACT(EPOCH ...)}) override this hook.
     */
    default String timeColumnAsSeconds(String columnSql, TypeDescriptor timeType) {
        var enc = timeType != null ? timeType.getTypeEncoding() : null;
        if (enc == null) {
            return columnSql;
        }
        // One definition, shared with comparison-operand reconciliation: EncodingLattice is where
        // "what does this encoded TIME mean in seconds" lives. TIME_SECONDS_FROM_MIDNIGHT converts
        // to itself, i.e. is returned unchanged.
        return EncodingLattice.convertSql(
                columnSql, enc, CoreTypeEncoding.TIME_SECONDS_FROM_MIDNIGHT);
    }

    /**
     * A boolean expression standing alone as a predicate — {@code FILTER p.discontinued}.
     *
     * <p>Most engines accept a boolean column bare in a WHERE clause; SQL Server does not, because
     * BIT is a value type rather than a predicate. An <em>encoded</em> boolean is never bare on any
     * engine: the column physically holds 0/1 or 'Y'/'N', so the predicate is derived from the
     * encoding and is portable arithmetic or text comparison.
     */
    default String booleanPredicate(String sql, TypeDescriptor type) {
        TypeEncoding enc = type != null ? type.getTypeEncoding() : null;
        if (CoreTypeEncoding.BOOLEAN_FROM_INTEGER.equals(enc)) {
            return sql + " <> 0";
        }
        if (CoreTypeEncoding.BOOLEAN_FROM_TEXT.equals(enc)) {
            return sql + " = 'Y'";
        }
        return sql;
    }

    default String mapOperator(String op) {
        if ("ISNULL".equalsIgnoreCase(op)) return "IS NULL";
        return op;
    }

    default String renderComparison(
            SqlSelectRenderer renderer,
            Expression left,
            TypeDescriptor leftType,
            String op,
            List<Expression> right,
            int indent) {
        return renderComparison(renderer, left, leftType, op, right, indent, false);
    }

    /**
     * As {@link #renderComparison}, but {@code negated} asks for the operator's own negative form —
     * {@code IS NOT NULL}, {@code NOT IN}, {@code NOT LIKE}, {@code NOT BETWEEN} — instead of
     * wrapping the positive form in {@code NOT (…)}. Returns {@code null} when the operator has no
     * such form, leaving the caller to keep the structural negation.
     *
     * <p>Worth folding because the negative forms are the idiomatic SQL and because some optimisers
     * key anti-join and index decisions off them rather than off {@code NOT (x IN …)}. The two are
     * equivalent in three-valued logic, so this is a rendering choice, not a semantic one.
     */
    default String renderComparison(
            SqlSelectRenderer renderer,
            Expression left,
            TypeDescriptor leftType,
            String op,
            List<Expression> right,
            int indent,
            boolean negated) {
        String leftSql = renderer.toSql(left, indent);
        if (isWallClockType(leftType) && !isLiteral(left) && !right.isEmpty()) {
            TypeDescriptor rightType;
            try {
                rightType = renderer.resolveType(right.get(0));
            } catch (RuntimeException unresolved) {
                rightType = null;
            }
            if (isInstantType(rightType)) {
                leftSql = wallClockToInstant(leftSql, renderer.getModelZone());
            }
        }
        // An EPOCH count against a wall-clock that is not a literal: no engine compares a number
        // with a timestamp the way the query means it (DuckDB, PostgreSQL and SQL Server refuse,
        // MariaDB compares the digits and answers wrongly). The count is read in the model zone
        // first, so both sides are wall-clocks on one clock.
        if (isEpochType(leftType) && !right.isEmpty()) {
            TypeDescriptor rightType;
            try {
                rightType = renderer.resolveType(right.get(0));
            } catch (RuntimeException unresolved) {
                rightType = null;
            }
            if (isWallClockType(rightType) && !isLiteral(right.get(0))) {
                leftSql = materializeInstantLeft(leftSql, leftType, renderer.getModelZone());
            }
        }

        // Catalog-driven: resolve the operator by its surface text and render
        // through its (possibly dialect-overridden) template. Operands still
        // flow through operand(...) so comparison encoding reconciliation applies.
        // Argument-family constraints (e.g. LIKE requires TEXT) are enforced by
        // FunctionValidator, not here.
        // Two encoded columns compared with each other: bring both to their lossless common
        // encoding before the operator sees them (see encodingReconciliation).
        ConditionalReconciler.Result reconciled = encodingReconciliation(renderer, left, right);

        SqlTemplate template = operatorTemplate(renderer, op, right, negated);
        if (template != null) {
            List<String> operands = new ArrayList<>();
            operands.add(convert(renderer, reconciled, 0, leftSql));
            for (int i = 0; i < right.size(); i++) {
                operands.add(
                        convert(
                                renderer,
                                reconciled,
                                i + 1,
                                operand(renderer, right.get(i), leftType, indent)));
            }
            return template.fill(operands);
        }
        if (negated) {
            return null; // no folded form for this operator — caller keeps NOT (…)
        }
        leftSql = convert(renderer, reconciled, 0, leftSql);

        // Fallback for operators not in the catalog (e.g. a custom `op=ID` from
        // the grammar): the legacy structural rendering.
        String mappedOp = mapOperator(op);
        List<String> rightSql = new ArrayList<>(right.size());
        for (int i = 0; i < right.size(); i++) {
            rightSql.add(
                    convert(
                            renderer,
                            reconciled,
                            i + 1,
                            operand(renderer, right.get(i), leftType, indent)));
        }
        if (SqlSelectRenderer.isInterval(op)) {
            return leftSql + " " + mappedOp + " " + rightSql.get(0) + " AND " + rightSql.get(1);
        } else if (SqlSelectRenderer.isSet(op)) {
            return leftSql + " " + mappedOp + " (" + String.join(", ", rightSql) + ")";
        } else if (right.isEmpty()) {
            return leftSql + " " + mappedOp;
        } else {
            return leftSql + " " + mappedOp + " " + String.join(" ", rightSql);
        }
    }

    /**
     * The lossless common encoding for a comparison whose operands are <em>columns stored under
     * different encodings</em> — e.g. an EPOCH:SECONDS column compared with an EPOCH:MILLIS one,
     * which meet on millis because seconds→millis is exact and the reverse is not.
     *
     * <p>Deliberately narrow. Literal operands are left alone, because encoding a literal to match
     * a column is already handled — and handled better, at the literal's own precision — by {@link
     * #renderComparisonOperand} and its dialect overrides. Applying the lattice there too would
     * convert twice. So this returns {@code null} (no conversion) unless at least two operands are
     * non-literal and carry a genuine, non-NATIVE encoding, and those encodings actually differ.
     *
     * <p>Note that this is the only path that can convert the <em>left</em> operand: the
     * per-operand hook only ever sees right-hand operands, so on its own it can only coerce right
     * into left's encoding, never pick the lossless direction.
     */
    private ConditionalReconciler.Result encodingReconciliation(
            SqlSelectRenderer renderer, Expression left, List<Expression> right) {
        List<Expression> all = new ArrayList<>(right.size() + 1);
        all.add(left);
        all.addAll(right);

        List<TypeDescriptor> types = new ArrayList<>(all.size());
        int encoded = 0;
        Set<TypeEncoding> distinct = new LinkedHashSet<>();
        for (Expression e : all) {
            TypeDescriptor t = isLiteral(e) ? null : resolveOrNull(renderer, e);
            types.add(t);
            TypeEncoding enc = t == null ? null : t.getTypeEncoding();
            if (enc != null && !(enc instanceof NativeEncoding)) {
                encoded++;
                distinct.add(enc);
            }
        }
        if (encoded < 2 || distinct.size() < 2) {
            return null; // nothing to reconcile, or not our case
        }
        try {
            return ConditionalReconciler.reconcile(types);
        } catch (ConditionalReconciler.ReconcileException unreconcilable) {
            return null; // reported by FunctionValidator; render unchanged
        }
    }

    /** Operand {@code i}'s SQL, wrapped in its reconciliation conversion when there is one. */
    private static String convert(
            SqlSelectRenderer renderer,
            ConditionalReconciler.Result reconciled,
            int i,
            String sql) {
        return reconciled == null
                ? sql
                : ConditionalReconciler.convert(renderer, reconciled, i, sql);
    }

    /**
     * A written-out value rather than something the schema types — see {@link
     * #encodingReconciliation}.
     */
    private static boolean isLiteral(Expression e) {
        return e.getText() != null
                || e.getNumber() != null
                || e.getDuration() != null
                || e.getLocalDate() != null
                || e.getLocalTime() != null
                || e.getLocalDateTime() != null
                || e.getBool() != null
                || e.isNull();
    }

    private static TypeDescriptor resolveOrNull(SqlSelectRenderer renderer, Expression e) {
        try {
            return renderer.resolveType(e);
        } catch (RuntimeException unresolved) {
            return null;
        }
    }

    /**
     * The template to render {@code op} with: the catalog's, or — when {@code negated} — the
     * operator's negative form. Null means "no template", which for the positive case falls back to
     * the legacy structural rendering and for the negative case means the negation cannot be
     * folded.
     *
     * <p>Also the one place that knows a set operand may be a subquery. {@code IN} is declared as
     * {@code {0} IN ({1*})} for a value list, but a subquery operand renders with parentheses of
     * its own, so the declared pair would produce {@code IN ((SELECT …))}. A single subquery
     * operand therefore uses the paren-free variant.
     */
    private SqlTemplate operatorTemplate(
            SqlSelectRenderer renderer, String op, List<Expression> right, boolean negated) {
        boolean subquerySet =
                SqlSelectRenderer.isSet(op)
                        && right.size() == 1
                        && right.get(0).getSelect() != null;
        if (negated) {
            String t = negatedOperatorTemplate(op);
            if (t == null) {
                return null;
            }
            return new SqlTemplate(subquerySet ? "{0} NOT IN {1}" : t);
        }
        if (subquerySet) {
            return new SqlTemplate("{0} IN {1}");
        }
        FunctionDefinition operator = operatorDefinition(renderer, op);
        return operator != null ? operator.getTemplate() : null;
    }

    /**
     * The negative form of an operator whose negation folds into a keyword, or null if it has none.
     * Symbol comparisons are deliberately absent: {@code NOT (a = b)} could render as {@code a <>
     * b}, but that reads as a different query rather than the same one negated, and the structural
     * form is already clear.
     */
    default String negatedOperatorTemplate(String op) {
        return switch (op == null ? "" : op.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "DISTINCT" -> "{0} IS NOT DISTINCT FROM {1}";
            case "ISNULL" -> "{0} IS NOT NULL";
            case "IN" -> "{0} NOT IN ({1*})";
            case "LIKE" -> "{0} NOT LIKE {1}";
            case "BETWEEN" -> "{0} NOT BETWEEN {1} AND {2}";
            default -> null;
        };
    }

    /**
     * The operator definition for {@code op} (resolved by surface text, e.g. {@code "="}, {@code
     * "BETWEEN"}), or {@code null} for an unregistered or custom operator. Only operator-fixity
     * entries with a template qualify.
     */
    private FunctionDefinition operatorDefinition(SqlSelectRenderer renderer, String op) {
        for (FunctionDefinition d : renderer.getFunctionRenderer().overloads(op)) {
            if (d.getFixity() != Fixity.PREFIX && d.getTemplate() != null) {
                return d;
            }
        }
        return null;
    }

    /**
     * Resolves the operand's own type once and hands both sides to {@link
     * #renderComparisonOperand}. The type is a best-effort hint for encoding reconciliation, so an
     * operand that can't be typed (subquery, identity, …) passes {@code null} rather than failing
     * the render.
     */
    private String operand(
            SqlSelectRenderer renderer, Expression e, TypeDescriptor leftType, int indent) {
        TypeDescriptor rightType;
        try {
            rightType = renderer.resolveType(e);
        } catch (RuntimeException unresolved) {
            rightType = null;
        }
        return renderComparisonOperand(renderer, e, leftType, rightType, indent);
    }

    /**
     * One operand of a comparison, given the types of <em>both</em> sides. The ANSI default just
     * renders the expression; dialects whose schemas may carry encoded columns opt in via {@link
     * TimeEncodings} — having {@code rightType} lets them reconcile two operands stored under
     * different encodings (e.g. TIME_FROM_INTEGER vs TIME_FROM_STRING), not just encode a literal
     * to match the left.
     */
    default String renderComparisonOperand(
            SqlSelectRenderer renderer,
            Expression expression,
            TypeDescriptor leftType,
            TypeDescriptor rightType,
            int indent) {
        // BOOLEAN column vs TRUE/FALSE: write the literal the way the column stores it (1/0 or
        // 'Y'/'N'); a native column falls through to the dialect's own literal.
        java.util.Optional<String> bool = BooleanEncodings.literalOperand(leftType, expression);
        if (bool.isPresent()) {
            return bool.get();
        }
        // INTERVAL column vs duration literal: render the duration in the column's encoding
        // (numeric count / ISO string), so both operands share one physical representation.
        java.util.Optional<String> interval =
                IntervalEncodings.durationOperand(leftType, expression);
        if (interval.isPresent()) {
            return interval.get();
        }
        // EPOCH / epoch-day column vs a date/timestamp literal: render the literal as the matching
        // integer count, so the bare (index-friendly) column compares against an integer, not a
        // literal.
        java.util.Optional<String> epoch =
                EpochEncodings.literalOperand(leftType, expression, renderer.getModelZone());
        if (epoch.isPresent()) {
            return epoch.get();
        }
        // INSTANT (timestamptz) column vs a date/timestamp literal: render the literal as the
        // matching
        // absolute instant (taken in the model zone), so the comparison does not lean on the
        // engine's
        // implicit coercion of a bare naive string (which fails on SQL Server / Trino).
        java.util.Optional<java.time.Instant> instant =
                InstantEncodings.literalInstant(leftType, expression, renderer.getModelZone());
        if (instant.isPresent()) {
            return instantLiteral(instant.get(), renderer.getModelZone());
        }
        // INSTANT column vs a wall-clock that is not a literal: now(), today(), a model-zone
        // column,
        // an expression of them. A wall-clock names no instant until its zone is said.
        if (isInstantType(leftType) && isWallClockType(rightType) && !isLiteral(expression)) {
            return wallClockToInstant(renderer.toSql(expression, indent), renderer.getModelZone());
        }
        // A wall-clock against an EPOCH count that is not a literal: the count is the one read in
        // the
        // model zone (see renderComparison).
        if (isWallClockType(leftType) && isEpochType(rightType) && !isLiteral(expression)) {
            return materializeInstantLeft(
                    renderer.toSql(expression, indent), rightType, renderer.getModelZone());
        }
        return renderer.toSql(expression, indent);
    }

    private static boolean isEpochType(TypeDescriptor type) {
        return type != null && type.getTypeEncoding() instanceof EpochTypeEncoding;
    }

    private static boolean isInstantType(TypeDescriptor type) {
        return type != null && isInstant(type.getTypeEncoding());
    }

    /**
     * A TIMESTAMP that is a model-zone wall-clock: not a point in time stored as an INSTANT or an
     * EPOCH count, which name an instant themselves.
     */
    private static boolean isWallClockType(TypeDescriptor type) {
        return type != null
                && CoreTypeFamily.TIMESTAMP.equals(type.getTypeFamily())
                && !isInstant(type.getTypeEncoding())
                && !(type.getTypeEncoding() instanceof EpochTypeEncoding);
    }
}
