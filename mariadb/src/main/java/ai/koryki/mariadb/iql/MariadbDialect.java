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
package ai.koryki.mariadb.iql;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.catalog.types.CoreTypeEncoding;
import ai.koryki.catalog.types.CoreTypeFamily;
import ai.koryki.catalog.types.Families;
import ai.koryki.catalog.types.TypeDescriptor;
import ai.koryki.catalog.types.WallClockEncoding;
import ai.koryki.iql.NestedSql;
import ai.koryki.iql.SqlDialect;
import ai.koryki.iql.SqlSelectRenderer;
import ai.koryki.iql.functions.*;
import ai.koryki.iql.functions.catalog.DateTimeFunctions;
import ai.koryki.iql.query.Duration;
import ai.koryki.iql.query.Expression;
import ai.koryki.iql.query.Function;
import ai.koryki.iql.query.Selector;
import ai.koryki.iql.typing.TimeEncodings;
import ai.koryki.mariadb.iql.validate.MariadbValidator;
import java.util.ArrayList;
import java.util.List;

public class MariadbDialect implements SqlDialect {

    public static final SqlDialect INSTANCE = new MariadbDialect();

    private MariadbDialect() {}

    /**
     * A MariaDB {@code TIMESTAMP} is an instant that the session shows in its own zone, so the
     * value is converted from {@code @@session.time_zone} to the model zone. UTC is spelled as an
     * offset, which needs no time-zone tables; a named zone needs them loaded, as it does
     * everywhere else on this engine.
     */
    @Override
    public String instantToWallClock(String instantSql, java.time.ZoneId zone) {
        String target = SqlDialect.isUtc(zone) ? "+00:00" : zone.getId();
        return "CONVERT_TZ(" + instantSql + ", @@session.time_zone, '" + target + "')";
    }

    /**
     * {@code now} is {@code CURRENT_TIMESTAMP}; {@code clock_now} is {@code SYSDATE()}, the real
     * time.
     */
    @Override
    public String currentInstant(boolean statementFixed) {
        return statementFixed ? "CURRENT_TIMESTAMP" : "SYSDATE()";
    }

    /**
     * MariaDB and MySQL reserve these on top of the standard's.
     *
     * <p>{@code key} and {@code index} are the ones a schema author trips over; {@code rank},
     * {@code lead} and {@code lag} became reserved when the window functions arrived and catch
     * older schemas out. {@code interval} is reserved here and nowhere else among the eight.
     */
    private static final java.util.Set<String> RESERVED =
            java.util.Set.of(
                    "accessible",
                    "analyze",
                    "asensitive",
                    "before",
                    "call",
                    "cascade",
                    "change",
                    "condition",
                    "continue",
                    "database",
                    "databases",
                    "day_hour",
                    "day_microsecond",
                    "day_minute",
                    "day_second",
                    "delayed",
                    "describe",
                    "deterministic",
                    "distinctrow",
                    "div",
                    "dual",
                    "each",
                    "elseif",
                    "enclosed",
                    "escaped",
                    "exit",
                    "explain",
                    "float4",
                    "float8",
                    "force",
                    "fulltext",
                    "general",
                    "groups",
                    "high_priority",
                    "hour_microsecond",
                    "hour_minute",
                    "hour_second",
                    "if",
                    "ignore",
                    "index",
                    "infile",
                    "inout",
                    "int1",
                    "int2",
                    "int3",
                    "int4",
                    "int8",
                    "interval",
                    "iterate",
                    "key",
                    "keys",
                    "kill",
                    "lag",
                    "lead",
                    "leave",
                    "lines",
                    "load",
                    "localtime",
                    "localtimestamp",
                    "lock",
                    "long",
                    "longblob",
                    "longtext",
                    "loop",
                    "low_priority",
                    "match",
                    "mediumblob",
                    "mediumint",
                    "mediumtext",
                    "middleint",
                    "minute_microsecond",
                    "minute_second",
                    "mod",
                    "modifies",
                    "no_write_to_binlog",
                    "optimize",
                    "option",
                    "optionally",
                    "out",
                    "outfile",
                    "purge",
                    "range",
                    "rank",
                    "read",
                    "reads",
                    "read_write",
                    "regexp",
                    "release",
                    "rename",
                    "repeat",
                    "replace",
                    "require",
                    "resignal",
                    "restrict",
                    "return",
                    "rlike",
                    "rows",
                    "schemas",
                    "second_microsecond",
                    "sensitive",
                    "separator",
                    "show",
                    "signal",
                    "spatial",
                    "specific",
                    "sql_big_result",
                    "sql_calc_found_rows",
                    "sql_small_result",
                    "sqlexception",
                    "sqlstate",
                    "sqlwarning",
                    "ssl",
                    "starting",
                    "straight_join",
                    "terminated",
                    "tinyblob",
                    "tinyint",
                    "tinytext",
                    "trigger",
                    "undo",
                    "unlock",
                    "unsigned",
                    "usage",
                    "use",
                    "utc_date",
                    "utc_time",
                    "utc_timestamp",
                    "varbinary",
                    "varcharacter",
                    "while",
                    "write",
                    "xor",
                    "year_month",
                    "zerofill");

    @Override
    public boolean supportsFullJoin() {
        return false;
    }

    /** One name in front of a table: the schema. */
    @Override
    public int maxQualifierParts() {
        return 1;
    }

    @Override
    public boolean isReserved(String name) {
        return SqlDialect.super.isReserved(name)
                || RESERVED.contains(name.toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Backticks.
     *
     * <p>MariaDB and MySQL read a double-quoted name as a string literal unless {@code ANSI_QUOTES}
     * is set in the session, and whether it is set is not ours to know. A backtick means the same
     * thing in both modes.
     */
    @Override
    public String quote(String identifier) {
        return '`' + identifier.replace("`", "``") + '`';
    }

    /** UTC as an offset, which needs no time-zone tables; a named zone needs them loaded. */
    /**
     * MariaDB moves a value in the skipped stretch to the instant of the change (02:30 on the
     * night New York goes forward is 03:00 daylight time). It is recognisable by not coming back
     * to the same wall-clock; the value is then read an interval of the skip earlier, where it
     * exists, and the skip added to the instant.
     */
    @Override
    public String wallClockToUtc(
            String valueSql, java.time.ZoneId zone, String fromSql, String utcSql) {
        String native_ = zoneShiftTimestamp(valueSql, fromSql, utcSql);
        int skipped = zone == null ? 0 : SqlDialect.skippedMinutes(zone);
        if (skipped == 0) {
            return native_;
        }
        String before = timestampPlusPartialHour("" + SqlDialect.atomic(valueSql), -skipped);
        String shifted =
                timestampPlusPartialHour(zoneShiftTimestamp(before, fromSql, utcSql), skipped);
        return "(CASE WHEN "
                + zoneShiftTimestamp(native_, utcSql, fromSql)
                + " = "
                + SqlDialect.atomic(valueSql)
                + " THEN "
                + native_
                + " ELSE "
                + shifted
                + " END)";
    }

    /** {@code CONVERT_TZ} takes the first occurrence of a repeated stretch in every zone (measured). */
    @Override
    public boolean wallClockToUtcReadsRepeatedHourFirst() {
        return true;
    }

    @Override
    public String dateToTimestamp(String dateSql) {
        return "CAST(" + dateSql + " AS DATETIME)";
    }

    @Override
    public String zoneNameSql(java.time.ZoneId zone) {
        return SqlDialect.isUtc(zone) ? "'+00:00'" : "'" + zone.getId() + "'";
    }

    @Override
    public String timestampPlusHours(String timestampSql, int hours) {
        return "("
                + timestampSql
                + (hours < 0 ? " - " : " + ")
                + "INTERVAL "
                + Math.abs(hours)
                + " HOUR)";
    }

    @Override
    public String timestampPlusPartialHour(String timestampSql, int minutes) {
        return "("
                + timestampSql
                + (minutes < 0 ? " - " : " + ")
                + "INTERVAL "
                + Math.abs(minutes)
                + " MINUTE)";
    }

    @Override
    public String zoneShiftTimestamp(String valueSql, String fromZoneSql, String toZoneSql) {
        return "CONVERT_TZ(" + valueSql + ", " + fromZoneSql + ", " + toZoneSql + ")";
    }

    /**
     * Doubles backslashes. MariaDB reads them as escapes <em>inside</em> string literals, unlike
     * the SQL standard and unlike every other dialect supported here. A written {@code '\d+'}
     * therefore reached the database as {@code d+}.
     *
     * <p>Measured on {@code expression/backslash_literal}: {@code regexp_substr(phone, '\d+')}
     * returned nothing here while duckdb, postgresql, oracle and trino returned {@code 030}. No
     * error, just an empty field — the nastiest kind, because it looks like a missing match. Every
     * string is affected; a regex only makes it most visible.
     *
     * <p>At this point {@code \'} has already become {@code ''} (SqlSelectRenderer), so the
     * remaining backslashes are the author's intent. The alternative would be {@code
     * sql_mode=NO_BACKSLASH_ESCAPES} on the connection, but that changes the behaviour of the whole
     * session instead of only the literals koryki emits itself.
     */
    @Override
    public String textLiteral(String quoted) {
        return quoted.replace("\\", "\\\\");
    }

    // ---- nested values: selectors -------------------------------------------------------------

    /**
     * MariaDB has no collection, object or map type: the only nested value is JSON. A selector
     * chain is one path, counted from 0, with {@code last} for the end ({@code JSON_EXTRACT} does
     * not know it, {@code JSON_VALUE} and {@code JSON_QUERY} do). {@code JSON_VALUE} answers a
     * scalar and {@code JSON_QUERY} an object or a list, each NULL for the other kind, so the two
     * together answer whatever the path finds. Paths are lax in a way the other engines are not: an
     * object counts as a list of one ({@code $[0]} answers the object), so each step is guarded by
     * the {@code JSON_TYPE} of the value it is applied to, a position needing an ARRAY and a name
     * an OBJECT. A scalar string comes back without its quotes, as JSON_VALUE gives it.
     */
    /**
     * Already the scalar: JSON_VALUE answers a string without its quotes, and what JSON_QUERY
     * answers, an object or a list, is its JSON text, which is all a scalar can be of it here.
     */
    @Override
    public String jsonScalar(String json) {
        return json;
    }

    /**
     * JSON_VALUE answers the text 'true' or 'false'; comparing a text with 0 would call both true.
     */
    @Override
    public String jsonBoolean(String scalar) {
        return "(" + scalar + " = 'true')";
    }

    @Override
    public NestedSupport nestedSupport() {
        return NestedSupport.jsonOnly("MariaDB", true);
    }

    @Override
    public String selection(String base, TypeDescriptor baseType, List<Selector> steps) {
        if (!CoreTypeFamily.JSON.equals(baseType.getTypeFamily())) {
            throw new KorykiaiException(
                    "MariaDB cannot select from "
                            + baseType.portable()
                            + " with a selector: only JSON is a nested value here");
        }
        // no bind-once, unlike the other dialects: a derived table in FROM cannot refer to the
        // outer query here ("Unknown table"), so the base is written wherever it is needed
        List<String> paths =
                NestedSql.jsonPaths(
                        steps, "$", NestedSql.FromEnd.LAST, NestedSql.Quoting.DOT, "MariaDB");
        List<String> guards = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            guards.add(
                    "JSON_TYPE(JSON_QUERY("
                            + base
                            + ", "
                            + NestedSql.literal(INSTANCE, paths.get(i))
                            + ")) = '"
                            + (steps.get(i).getIndex() != null ? "ARRAY" : "OBJECT")
                            + "'");
        }
        String last = NestedSql.literal(INSTANCE, paths.get(steps.size()));
        return "CASE WHEN "
                + String.join(" AND ", guards)
                + " THEN COALESCE(JSON_QUERY("
                + base
                + ", "
                + last
                + "), JSON_VALUE("
                + base
                + ", "
                + last
                + ")) END";
    }

    private static final FunctionRenderer FUNCTION_RENDERER = buildFunctionRenderer();

    @Override
    public FunctionRenderer getFunctionRenderer() {
        return FUNCTION_RENDERER;
    }

    /** The column type of a scalar read out of JSON by {@code JSON_TABLE}. */
    private static String jsonTableType(TypeDescriptor type) {
        var family = type.getTypeFamily();
        if (CoreTypeFamily.INTEGER.equals(family)) {
            return "INT";
        } else if (CoreTypeFamily.FLOAT.equals(family)) {
            return "DOUBLE";
        } else if (CoreTypeFamily.DECIMAL.equals(family)) {
            return "DECIMAL(38, 10)";
        } else if (CoreTypeFamily.BOOLEAN.equals(family)) {
            return "TINYINT(1)";
        } else if (CoreTypeFamily.TEXT.equals(family)) {
            return "VARCHAR(4000)";
        }
        throw new KorykiaiException(
                "a JSON member of " + type.portable() + " is not read as a column");
    }

    private static String backtick(String name) {
        return "`" + name.replace("`", "``") + "`";
    }

    /**
     * {@code JOIN JSON_TABLE(list, '$[*]' COLUMNS (...)) i ON TRUE}: a JSON array made into rows,
     * with the position as {@code ordinal FOR ORDINALITY} and a column of its own, typed, for each
     * member of an object element, or {@code value} for any other.
     */
    @Override
    public String unnestJoin(
            boolean outer,
            String list,
            TypeDescriptor element,
            String alias,
            boolean ordinal,
            String condition) {
        List<String> columns = new java.util.ArrayList<>();
        columns.add("ordinal FOR ORDINALITY");
        if (CoreTypeFamily.STRUCT.equals(element.getTypeFamily())) {
            for (String field : element.fieldNames()) {
                columns.add(
                        backtick(field)
                                + " "
                                + jsonTableType(element.field(field).orElseThrow())
                                + " PATH "
                                + NestedSql.literal(INSTANCE, NestedSql.jsonMemberPath(field)));
            }
        } else {
            columns.add("`value` " + jsonTableType(element) + " PATH '$'");
        }
        return (outer ? "LEFT OUTER" : "INNER")
                + " JOIN JSON_TABLE("
                + list
                + ", '$[*]' COLUMNS ("
                + String.join(", ", columns)
                + ")) "
                + alias
                + " ON "
                + (condition == null ? "TRUE" : condition);
    }

    @Override
    public String unnestColumn(String alias, TypeDescriptor element, String column) {
        return alias + "." + backtick(column);
    }

    private static FunctionRenderer buildFunctionRenderer() {
        FunctionRegistry registry = StandardFunctions.registry();
        // a JSON array the catalog declares is made into rows by JSON_TABLE
        registry.register(ai.koryki.iql.functions.catalog.ListFunctions.supported("unnest"));
        // to_text is the rolled-out, tested function: keep its dialect cast-type override.
        // MariaDB has no IS [NOT] DISTINCT FROM (verified: syntax error); <=> is its null-safe
        // equal, so the distinctness operator is its negation.
        registry.override("DISTINCT", "NOT ({0} <=> {1})");
        registry.overrideAll("to_text", "CAST({0} AS CHAR)");
        // random() is documented as 0.0 <= x < 1.0 and went to every engine verbatim; measured,
        // MariaDB answered "FUNCTION demo.random does not exist". RAND() is its spelling.
        registry.override("random", "RAND()");
        registry.override("trunc", 1, "TRUNCATE({0}, 0)");
        registry.override("trunc", 2, "TRUNCATE({0}, {1})");
        registry.override("days_between", "TIMESTAMPDIFF(DAY, {0}, {1})");
        registry.override("months_between", "TIMESTAMPDIFF(MONTH, {0}, {1})");
        registry.override("month_end", "LAST_DAY({0})");
        registry.override("week_begin", "(DATE({0}) - INTERVAL WEEKDAY({0}) DAY)");
        registry.override("week_end", "(DATE({0}) - INTERVAL WEEKDAY({0}) DAY + INTERVAL 6 DAY)");
        registry.override(
                "quarter_end",
                "LAST_DAY(MAKEDATE(YEAR({0}), 1) + INTERVAL (QUARTER({0}) * 3 - 1) MONTH)");
        registry.override("year_end", "LAST_DAY(MAKEDATE(YEAR({0}), 1) + INTERVAL 11 MONTH)");

        // string functions (MySQL/MariaDB spellings)
        registry.override("char_length", "CHAR_LENGTH({0})"); // character count, not bytes
        registry.override("to_hex", "HEX({0})");
        // MariaDB has no character-set trim: TRIM(BOTH x FROM s) removes a substring, not a set
        // of characters, and would give the wrong 'helloba' for trim('abhelloba','ab'). This used
        // to carry only the one-argument template, so the two-argument call died on SqlTemplate's
        // too-many-operands guard -- named, but without a position, without the UNSUPPORTED
        // category, and therefore with a hand-written ignore= marker on the fixture whose own
        // comment had to explain that it is precisely NOT a difference in the result.
        registry.override("trim", "TRIM({0})");
        registry.unsupported("trim", 2);
        registry.override("starts_with", "(LEFT({0}, CHAR_LENGTH({1})) = {1})");
        registry.override("overlay", "INSERT({0}, {2}, {3}, {1})");
        registry.override("string_agg", 2, "GROUP_CONCAT({0} SEPARATOR {1})");
        registry.override("string_agg", 3, "GROUP_CONCAT({0} ORDER BY {2} SEPARATOR {1})");
        registry.override("week", "WEEKOFYEAR({0})");
        registry.override("dayofweek", "(WEEKDAY({0}) + 1)");
        // MariaDB's LAG/LEAD take only (expr, offset) -- they have no third parameter for the
        // default used on rows without a neighbour. Measured: a syntax error right at " 0)".
        // Emulating it as COALESCE(LAG(x, n), default) does not work: the renderer appends the
        // OVER clause AFTER the body, so it would land outside the COALESCE.
        registry.unsupported("lag", 3);
        registry.unsupported("lead", 3);
        registry.windowUnsupported(
                "count_distinct"); // COUNT(DISTINCT ...) cannot be a window function here
        // Measured: MariaDB takes the comma list and rejects the row constructor.
        registry.override("count_distinct", 2, "COUNT(DISTINCT {*})");
        registry.windowUnsupported(
                "string_agg"); // MySQL/MariaDB: GROUP_CONCAT cannot be a window function
        registry.override("split_part", "SUBSTRING_INDEX(SUBSTRING_INDEX({0}, {1}, {2}), {1}, -1)");
        registry.override("regexp_like", "({0} REGEXP {1})");

        // numeric/temporal casts — MySQL CAST target types (no BIGINT/SMALLINT/BOOLEAN/TIMESTAMP)
        // concat skips NULL arguments -- so documented, and so duckdb, postgresql, oracle, sqlite
        // and mssql behave. Here CONCAT returned NULL for the WHOLE result on a NULL argument,
        // measured on concat_null. concat_ws skips NULL by definition, and with an empty separator
        // it is the same as concat.
        registry.override("concat", "concat_ws('', {*})");
        registry.override("to_bigint", "CAST({0} AS SIGNED)");
        registry.override("to_smallint", "CAST({0} AS SIGNED)");
        registry.override("to_boolean", "({0} <> 0)");
        registry.override("to_timestamp", "CAST({0} AS DATETIME)");

        // date/time construction & distance
        registry.override("make_time", "MAKETIME({0}, {1}, {2})");
        registry.override("make_date", "STR_TO_DATE(CONCAT({0}, '-', {1}, '-', {2}), '%Y-%m-%d')");
        registry.override(
                "make_timestamp",
                "STR_TO_DATE(CONCAT({0}, '-', {1}, '-', {2}, ' ', "
                        + "{3}, ':', {4}, ':', {5}), '%Y-%m-%d %H:%i:%s')");
        registry.override(
                "years_between", "TIMESTAMPDIFF(YEAR, {0}, {1})"); // canonical uses PG age()

        // period boundaries — the canonical *_begin templates emit a literal date_trunc(...) call,
        // so they need their own MySQL rendering (they don't route through the date_trunc
        // override).
        registry.override(
                "minute_begin", "CAST(DATE_FORMAT({0}, '%Y-%m-%d %H:%i:00') AS DATETIME)");
        registry.override("hour_begin", "CAST(DATE_FORMAT({0}, '%Y-%m-%d %H:00:00') AS DATETIME)");
        registry.override("day_begin", "CAST(DATE({0}) AS DATETIME)");
        registry.override(
                "month_begin", "(MAKEDATE(YEAR({0}), 1) + INTERVAL (MONTH({0}) - 1) MONTH)");
        registry.override(
                "quarter_begin",
                "(MAKEDATE(YEAR({0}), 1) + INTERVAL (QUARTER({0}) - 1) * 3 MONTH)");
        registry.override("year_begin", "MAKEDATE(YEAR({0}), 1)");

        // date_trunc itself (invoked directly)
        registry.register(
                new FunctionDefinition("date_trunc", ReturnTypes.ARG1) {
                    @Override
                    protected String renderBody(
                            SqlSelectRenderer renderer, Function function, int indent) {
                        String unit =
                                renderer.toSql(function.getArguments().get(0), indent)
                                        .replace("'", "");
                        String d = renderer.toSql(function.getArguments().get(1), indent);
                        return switch (unit) {
                            case "minute" ->
                                    "CAST(DATE_FORMAT(" + d + ", '%Y-%m-%d %H:%i:00') AS DATETIME)";
                            case "hour" ->
                                    "CAST(DATE_FORMAT(" + d + ", '%Y-%m-%d %H:00:00') AS DATETIME)";
                            case "day" -> "CAST(DATE(" + d + ") AS DATETIME)";
                            case "month" ->
                                    "(MAKEDATE(YEAR("
                                            + d
                                            + "), 1) + INTERVAL (MONTH("
                                            + d
                                            + ") - 1) MONTH)";
                            case "quarter" ->
                                    "(MAKEDATE(YEAR("
                                            + d
                                            + "), 1) + INTERVAL (QUARTER("
                                            + d
                                            + ") - 1) * 3 MONTH)";
                            case "year" -> "MAKEDATE(YEAR(" + d + "), 1)";
                            default ->
                                    throw new UnsupportedOperationException(
                                            "date_trunc unit not supported by MariaDB: " + unit);
                        };
                    }
                }.args(
                        FunctionArg.arg("unit", CoreTypeFamily.TEXT),
                        FunctionArg.arg("value", Families.TEMPORAL)));

        // to_char via DATE_FORMAT (format mask translated to MySQL tokens)
        registry.register(
                new FunctionDefinition("to_char", ReturnTypes.TEXT) {
                    @Override
                    protected String renderBody(
                            SqlSelectRenderer renderer, Function function, int indent) {
                        return "DATE_FORMAT("
                                + renderer.toSql(function.getArguments().get(0), indent)
                                + ", "
                                + mysqlFormat(
                                        renderer.toSql(function.getArguments().get(1), indent))
                                + ")";
                    }
                }.args(
                        FunctionArg.arg("value", Families.ANY),
                        FunctionArg.arg("format", CoreTypeFamily.TEXT)));

        // parse_date/time/timestamp(value, format) → STR_TO_DATE, which returns DATETIME;
        // DATE()/TIME() narrow it to the declared return type.
        registry.register(
                DateTimeFunctions.parseWithMask(
                        "parse_date",
                        ReturnTypes.DATE,
                        MariadbDialect::mysqlFormat,
                        (v, f) -> "DATE(STR_TO_DATE(" + v + ", " + f + "))"));
        registry.register(
                DateTimeFunctions.parseWithMask(
                        "parse_time",
                        ReturnTypes.TIME,
                        MariadbDialect::mysqlFormat,
                        (v, f) -> "TIME(STR_TO_DATE(" + v + ", " + f + "))"));
        registry.register(
                DateTimeFunctions.parseWithMask(
                        "parse_timestamp",
                        ReturnTypes.TIMESTAMP,
                        MariadbDialect::mysqlFormat,
                        (v, f) -> "STR_TO_DATE(" + v + ", " + f + ")"));

        // MySQL/MariaDB have no translate, format-mask to_number, initcap or regexp_count
        for (String fn : List.of("translate", "to_number", "initcap", "regexp_count")) {
            registry.unsupported(fn);
        }
        // No ordered-set aggregate syntax at all: WITHIN GROUP, and MEDIAN as a plain aggregate,
        // are both rejected outright. Measured 2026-09-27.
        for (String fn : List.of("median", "quantile_cont", "quantile_disc")) {
            registry.unsupported(fn);
        }
        registry.override("contains", "(LOCATE({1}, {0}) > 0)");
        registry.override("ends_with", "(RIGHT({0}, CHAR_LENGTH({1})) = {1})");
        // No approximate aggregates.
        registry.unsupported("approx_count_distinct");
        registry.unsupported("approx_percentile");

        // CAST never fails here: a text that is no number reads as 0, with a warning at most. A
        // conversion that gives a blank would have to guess what a number looks like.
        registry.unsupported("try_to_integer");
        registry.unsupported("try_to_bigint");
        registry.unsupported("try_to_smallint");
        registry.unsupported("try_to_float");
        registry.unsupported("try_to_double");
        registry.unsupported("try_to_decimal");
        registry.unsupported("try_to_date");
        registry.unsupported("try_to_timestamp");

        return registry;
    }

    /**
     * Translate a canonical KQL format literal to MySQL DATE_FORMAT tokens; non-literals pass
     * through.
     */
    private static String mysqlFormat(String rendered) {
        return FormatMask.translate(rendered, FormatMask.MYSQL);
    }

    // MariaDB/MySQL use the trailing "WITH ROLLUP" modifier instead of the
    // standard-SQL "GROUP BY ROLLUP (...)" grouping-set syntax.
    @Override
    public String rollupPrefix() {
        return "";
    }

    @Override
    public String rollupSuffix() {
        return " WITH ROLLUP";
    }

    // TIME(seconds-from-midnight) output + arithmetic render raw integers (SqlDialect default);
    // JdbcDatabase#read decodes the integer to a LocalTime.

    @Override
    public String renderEncodedArithmetic(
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
     * MariaDB date/time arithmetic. Two MariaDB-specifics force an override of the default:
     *
     * <ul>
     *   <li>It cannot add two INTERVALs together, so a multi-component duration must be
     *       <em>chained</em> on the date ({@code d - INTERVAL 1 DAY - INTERVAL 1 HOUR}), not
     *       wrapped as {@code d - (INTERVAL 1 DAY + INTERVAL 1 HOUR)}. Month-end is clamped by
     *       MariaDB itself, so chaining matches the model.
     *   <li>{@code DATE + INT} is numeric (yyyymmdd + n), so a DATE_FROM_EPOCH_DAY column must add
     *       its days as {@code INTERVAL <col> DAY}, not a bare {@code +}.
     * </ul>
     */
    /**
     * {@code DATE - DATE} is numeric yyyymmdd subtraction here — the same trap as {@code DATE +
     * INT} noted above, and it agrees with the day count only within a single month.
     */
    @Override
    public String dateDiffDays(String leftSql, String rightSql) {
        return "TIMESTAMPDIFF(DAY, " + rightSql + ", " + leftSql + ")";
    }

    @Override
    public String renderEncodedArithmetic(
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
        java.util.Optional<String> time =
                TimeEncodings.secondsArithmetic(
                        renderer, leftSql, leftType, operator, right, indent);
        if (time.isPresent()) {
            return time.get();
        }
        if (leftType != null
                && CoreTypeEncoding.DATE_FROM_EPOCH_DAY.equals(leftType.getTypeEncoding())) {
            leftSql = "(DATE '1970-01-01' + INTERVAL " + leftSql + " DAY)";
        }
        leftSql = materializeInstantLeft(leftSql, leftType, renderer.getModelZone());
        Duration dur = right.getDuration();
        if (dur != null) {
            StringBuilder sb = new StringBuilder(leftSql);
            // Calendar units are one step, not one per unit -- see SqlDialect.calendarFolded.
            for (Duration.Component c : SqlDialect.calendarFolded(dur)) {
                sb.append(' ').append(operator).append(' ').append(intervalComponent(c));
            }
            return sb.toString();
        }
        return leftSql + " " + operator + " " + renderer.toSql(right, indent);
    }

    /**
     * MariaDB has no {@code EXTRACT(EPOCH ...)}; {@code UNIX_TIMESTAMP} reads epoch-seconds (UTC
     * session).
     */
    @Override
    public String timestampToEpochSeconds(String expr, boolean instant) {
        return "UNIX_TIMESTAMP(" + expr + ")";
    }

    /**
     * MariaDB has no {@code make_timestamp}; {@code FROM_UNIXTIME(seconds)} → DATETIME (UTC
     * session).
     */
    @Override
    public String epochToTimestamp(String expr, java.time.temporal.ChronoUnit unit) {
        return "FROM_UNIXTIME(" + SqlDialect.secondsFromEpoch(expr, unit) + ")";
    }

    /**
     * {@code FROM_UNIXTIME} shows the instant in the <em>session</em> zone, which is UTC only
     * because the model zone pins it so. For another model zone the value is moved from the session
     * zone to the model zone, which is the identity for a pinned session and still right for one
     * that is not, instead of the default's shift from UTC, which counts the zone twice.
     */
    @Override
    public String epochToWallClock(
            String expr, java.time.temporal.ChronoUnit unit, java.time.ZoneId zone) {
        String local = epochToTimestamp(expr, unit);
        return SqlDialect.isUtc(zone) ? local : instantToWallClock(local, zone);
    }

    /**
     * MariaDB uses {@code CONCAT} ({@code ||} is logical OR); it casts the numbers to text
     * implicitly.
     */
    @Override
    public String pairText(String a, String b) {
        return "CONCAT(" + a + ", ';', " + b + ")";
    }

    /**
     * One duration component as a MariaDB {@code INTERVAL '<value>' <UNIT>} (QUARTAL→QUARTER,
     * ms→µs).
     */
    private static String intervalComponent(Duration.Component c) {
        return switch (c.unit()) {
            case MILLISECOND -> "INTERVAL '" + (c.value() * 1000) + "' MICROSECOND";
            case SECOND -> "INTERVAL '" + c.value() + "' SECOND";
            case MINUTE -> "INTERVAL '" + c.value() + "' MINUTE";
            case HOUR -> "INTERVAL '" + c.value() + "' HOUR";
            case DAY -> "INTERVAL '" + c.value() + "' DAY";
            case WEEK -> "INTERVAL '" + c.value() + "' WEEK";
            case MONTH -> "INTERVAL '" + c.value() + "' MONTH";
            case QUARTAL -> "INTERVAL '" + c.value() + "' QUARTER";
            case YEAR -> "INTERVAL '" + c.value() + "' YEAR";
        };
    }

    /**
     * MariaDB has {@code MOD} and {@code FLOOR} but not {@code EXTRACT(EPOCH …)}; {@code
     * TIME_TO_SEC} is the direct equivalent for a 'HH:MM:SS' text time. {@code CAST(… AS INTEGER)}
     * is not valid either, so the integer form stays in {@code FLOOR}.
     */
    @Override
    public String timeColumnAsSeconds(String columnSql, TypeDescriptor timeType) {
        var enc = timeType != null ? timeType.getTypeEncoding() : null;
        if (CoreTypeEncoding.TIME_FROM_INTEGER.equals(enc)) {
            return "FLOOR("
                    + columnSql
                    + " / 10000) * 3600"
                    + " + MOD(FLOOR("
                    + columnSql
                    + " / 100), 100) * 60"
                    + " + MOD("
                    + columnSql
                    + ", 100)";
        }
        if (CoreTypeEncoding.TIME_FROM_STRING.equals(enc)) {
            return "TIME_TO_SEC(" + columnSql + ")";
        }
        return SqlDialect.super.timeColumnAsSeconds(columnSql, timeType);
    }

    /** Negating distinctness gives plain {@code <=>} — no NOT wrapper needed. */
    @Override
    public String negatedOperatorTemplate(String op) {
        return "DISTINCT".equals(op) ? "{0} <=> {1}" : SqlDialect.super.negatedOperatorTemplate(op);
    }

    @Override
    public java.util.List<ai.koryki.iql.Collector<java.util.List<ai.koryki.iql.validate.Violation>>>
            validators(ai.koryki.iql.validate.ValidationContext context) {
        return java.util.List.of(new MariadbValidator(context));
    }

    /** MariaDB knows INTERVAL only inside date arithmetic; there is no interval value type. */
    @Override
    public ai.koryki.iql.SqlDialect.IntervalSupport intervalSupport() {
        return ai.koryki.iql.SqlDialect.IntervalSupport.NONE;
    }
}
