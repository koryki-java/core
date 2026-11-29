---
menuTitle: "PostgreSQL"
parent: "FUNCTIONS"
order: 25
---

<!-- Generated from the function catalog — do not edit. Delete this file and re-run the tests to regenerate. -->

# Function support: postgresql

What is specific to postgresql: the rendering column is filled in only where this dialect departs from the standard one. The canonical form, and the SQL every dialect generates for a sample query, are on the function pages.

| Function | Category | Kind | Status | Dialect rendering | Notes |
|---|---|---|---|---|---|
| < | comparison | scalar | standard |  |  |
| <= | comparison | scalar | standard |  |  |
| <> | comparison | scalar | standard |  |  |
| = | comparison | scalar | standard |  |  |
| > | comparison | scalar | standard |  |  |
| >= | comparison | scalar | standard |  |  |
| AND | logical | scalar | standard |  |  |
| BETWEEN | comparison | scalar | standard |  |  |
| DISTINCT | comparison | scalar | standard |  |  |
| IN | comparison | scalar | standard |  |  |
| ISNULL | comparison | scalar | standard |  |  |
| LIKE | comparison | scalar | standard |  |  |
| NOT | logical | scalar | standard |  |  |
| OR | logical | scalar | standard |  |  |
| abs | math | scalar | standard |  |  |
| acos | math | scalar | standard |  |  |
| add | arithmetic | scalar | standard |  |  |
| approx_count_distinct | aggregate | aggregate | unsupported | `—` |  |
| approx_percentile | aggregate | aggregate | unsupported | `—` |  |
| ascii | string | scalar | standard |  |  |
| asin | math | scalar | standard |  |  |
| at_zone | datetime | scalar | standard |  |  |
| atan | math | scalar | standard |  |  |
| atan2 | math | scalar | standard |  |  |
| avg | aggregate | aggregate | standard |  |  |
| bit_and | other | aggregate | native | `bit_and(…)` |  |
| bit_length | string | scalar | standard |  |  |
| bit_or | other | aggregate | native | `bit_or(…)` |  |
| bit_xor | other | aggregate | native | `bit_xor(…)` |  |
| calendar_distance | datetime | scalar | standard |  |  |
| case | conditional | scalar | standard |  |  |
| ceil | math | scalar | standard |  |  |
| char_length | string | scalar | standard |  |  |
| chr | string | scalar | standard |  |  |
| clock_now | datetime | scalar | overridden | `clock_timestamp()` |  |
| coalesce | conditional | scalar | standard |  |  |
| concat | string | scalar | standard |  |  |
| concat_ws | string | scalar | standard |  |  |
| contains | string | scalar | overridden | `(POSITION(substring IN string) > 0)` |  |
| cos | math | scalar | standard |  |  |
| count | aggregate | aggregate | standard |  |  |
| count_distinct | aggregate | aggregate | standard |  | no OVER clause |
| cume_dist | window | window | standard |  |  |
| date_trunc | datetime | scalar | standard |  |  |
| day | datetime | scalar | overridden | `EXTRACT(DAY FROM value)` |  |
| day_add | datetime | scalar | overridden | `(value + n * INTERVAL '1 day')` |  |
| day_begin | datetime | scalar | standard |  |  |
| dayofweek | datetime | scalar | overridden | `EXTRACT(ISODOW FROM value)` |  |
| dayofyear | datetime | scalar | overridden | `EXTRACT(DOY FROM value)` |  |
| days_between | datetime | scalar | overridden | `CAST(trunc(EXTRACT(EPOCH FROM (CAST(end AS timestamp) - CAST(start AS timestamp))) / 86400.0) AS INTEGER)` |  |
| degrees | math | scalar | standard |  |  |
| dense_rank | window | window | standard |  |  |
| divide | arithmetic | scalar | standard |  |  |
| ends_with | string | scalar | overridden | `(RIGHT(string, LENGTH(suffix)) = suffix)` |  |
| exp | math | scalar | standard |  |  |
| first_value | window | window | standard |  |  |
| floor | math | scalar | standard |  |  |
| format | other | scalar | native | `format(…)` |  |
| greatest | math | scalar | standard |  |  |
| hour | datetime | scalar | overridden | `EXTRACT(HOUR FROM value)` |  |
| hour_begin | datetime | scalar | standard |  |  |
| initcap | string | scalar | standard |  |  |
| lag | window | window | standard |  |  |
| last_value | window | window | standard |  |  |
| lead | window | window | standard |  |  |
| least | math | scalar | standard |  |  |
| left | string | scalar | standard |  |  |
| list | list | scalar | overridden | `ARRAY[value]` |  |
| list_agg | aggregate | aggregate | overridden | `array_agg(value) FILTER (WHERE value IS NOT NULL)` |  |
| list_all | lambda | scalar | overridden | `list_all(…) — dialect-specific rendering` |  |
| list_any | lambda | scalar | overridden | `list_any(…) — dialect-specific rendering` |  |
| list_avg | list | scalar | overridden | `(SELECT avg(_e::double precision) FROM unnest(list) AS _u(_e))` |  |
| list_concat | list | scalar | overridden | `array_cat(list, other)` |  |
| list_contains | list | scalar | overridden | `(list @> ARRAY[value])` |  |
| list_distinct | list | scalar | overridden | `list_sort(list_distinct(list), 'ASC', 'NULLS LAST')` |  |
| list_filter | lambda | scalar | overridden | `list_filter(…) — dialect-specific rendering` |  |
| list_max | list | scalar | overridden | `(SELECT max(_e) FROM unnest(list) AS _u(_e))` |  |
| list_min | list | scalar | overridden | `(SELECT min(_e) FROM unnest(list) AS _u(_e))` |  |
| list_reduce | lambda | scalar | unsupported | `—` |  |
| list_size | list | scalar | overridden | `cardinality(list)` |  |
| list_sort | list | scalar | overridden | `list_sort(…) — dialect-specific rendering` |  |
| list_sum | list | scalar | overridden | `(SELECT sum(_e) FROM unnest(list) AS _u(_e))` |  |
| list_transform | lambda | scalar | overridden | `list_transform(…) — dialect-specific rendering` |  |
| ln | math | scalar | standard |  |  |
| log | math | scalar | standard |  |  |
| log10 | math | scalar | standard |  |  |
| lower | string | scalar | standard |  |  |
| lpad | string | scalar | standard |  |  |
| ltrim | string | scalar | standard |  |  |
| make_date | datetime | scalar | standard |  |  |
| make_time | datetime | scalar | standard |  |  |
| make_timestamp | datetime | scalar | standard |  |  |
| max | aggregate | aggregate | standard |  |  |
| md5 | string | scalar | standard |  |  |
| median | aggregate | aggregate | overridden | `PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY value)` |  |
| min | aggregate | aggregate | standard |  |  |
| minus | arithmetic | scalar | standard |  |  |
| minute | datetime | scalar | overridden | `EXTRACT(MINUTE FROM value)` |  |
| minute_begin | datetime | scalar | standard |  |  |
| mod | math | scalar | standard |  |  |
| month | datetime | scalar | overridden | `EXTRACT(MONTH FROM value)` |  |
| month_add | datetime | scalar | overridden | `(value + n * INTERVAL '1 month')` |  |
| month_begin | datetime | scalar | standard |  |  |
| month_end | datetime | scalar | overridden | `CAST(date_trunc('month', value) + INTERVAL '1 month - 1 day' AS DATE)` |  |
| months_between | datetime | scalar | standard |  |  |
| multiply | arithmetic | scalar | standard |  |  |
| negate | arithmetic | scalar | standard |  |  |
| now | datetime | scalar | overridden | `statement_timestamp()` |  |
| nth_value | window | window | standard |  |  |
| ntile | window | window | standard |  |  |
| nullif | conditional | scalar | standard |  |  |
| octet_length | string | scalar | standard |  |  |
| overlay | string | scalar | standard |  |  |
| parse_date | datetime | scalar | overridden | `TO_DATE(value, format)` |  |
| parse_time | datetime | scalar | overridden | `TO_TIMESTAMP(value, format)::TIME` |  |
| parse_timestamp | datetime | scalar | overridden | `TO_TIMESTAMP(value, format)::TIMESTAMP` |  |
| percent_rank | window | window | standard |  |  |
| pi | math | scalar | standard |  |  |
| position | string | scalar | standard |  |  |
| power | math | scalar | standard |  | results differ |
| quantile_cont | aggregate | aggregate | standard |  |  |
| quantile_disc | aggregate | aggregate | standard |  |  |
| quarter | datetime | scalar | overridden | `EXTRACT(QUARTER FROM value)` |  |
| quarter_begin | datetime | scalar | standard |  |  |
| quarter_end | datetime | scalar | overridden | `CAST(date_trunc('quarter', value) + INTERVAL '3 months - 1 day' AS DATE)` |  |
| radians | math | scalar | standard |  |  |
| random | math | scalar | standard |  |  |
| rank | window | window | standard |  |  |
| regexp_count | pattern_matching | scalar | standard |  |  |
| regexp_like | pattern_matching | scalar | standard |  |  |
| regexp_replace | pattern_matching | scalar | overridden | `regexp_replace(string, pattern, replacement, 'g')` |  |
| regexp_substr | pattern_matching | scalar | standard |  |  |
| repeat | string | scalar | standard |  |  |
| replace | string | scalar | standard |  |  |
| reverse | string | scalar | standard |  |  |
| right | string | scalar | standard |  |  |
| round | math | scalar | overridden | `round(value)`<br>`round(CAST(value AS numeric), scale)` |  |
| row_number | window | window | standard |  |  |
| rpad | string | scalar | standard |  |  |
| rtrim | string | scalar | standard |  |  |
| second | datetime | scalar | overridden | `CAST(trunc(EXTRACT(SECOND FROM value)) AS INTEGER)` |  |
| sha256 | other | scalar | native | `sha256(…)` |  |
| sign | math | scalar | standard |  |  |
| sin | math | scalar | standard |  |  |
| split_part | string | scalar | standard |  |  |
| sqrt | math | scalar | standard |  |  |
| starts_with | string | scalar | standard |  |  |
| stddev_pop | aggregate | aggregate | standard |  |  |
| stddev_samp | aggregate | aggregate | standard |  |  |
| string_agg | aggregate | aggregate | standard |  |  |
| substring | string | scalar | standard |  |  |
| sum | aggregate | aggregate | standard |  |  |
| tan | math | scalar | standard |  |  |
| to_bigint | conversion | scalar | standard |  |  |
| to_boolean | conversion | scalar | overridden | `(value <> 0)` |  |
| to_char | formatting | scalar | standard |  |  |
| to_date | conversion | scalar | standard |  |  |
| to_decimal | conversion | scalar | standard |  |  |
| to_double | conversion | scalar | overridden | `CAST(value AS DOUBLE PRECISION)` |  |
| to_float | conversion | scalar | standard |  |  |
| to_hex | string | scalar | overridden | `upper(to_hex(number))` |  |
| to_integer | conversion | scalar | standard |  |  |
| to_number | formatting | scalar | standard |  |  |
| to_smallint | conversion | scalar | standard |  |  |
| to_text | conversion | scalar | standard |  |  |
| to_time | conversion | scalar | standard |  |  |
| to_timestamp | conversion | scalar | standard |  |  |
| to_utc | datetime | scalar | standard |  |  |
| to_varchar | conversion | scalar | standard |  |  |
| today | datetime | scalar | standard |  |  |
| translate | string | scalar | standard |  |  |
| trim | string | scalar | standard |  |  |
| trunc | math | scalar | overridden | `trunc(value)`<br>`trunc(CAST(value AS numeric), scale)` |  |
| try_to_bigint | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'bigint') THEN CAST(concat(value) AS BIGINT) END` |  |
| try_to_date | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'date') THEN CAST(concat(value) AS DATE) END` |  |
| try_to_decimal | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'numeric(precision,scale)') THEN CAST(concat(value) AS DECIMAL(precision, scale)) END` |  |
| try_to_double | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'double precision') THEN CAST(concat(value) AS DOUBLE PRECISION) END` |  |
| try_to_float | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'double precision') THEN CAST(concat(value) AS FLOAT) END` |  |
| try_to_integer | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'integer') THEN CAST(concat(value) AS INTEGER) END` |  |
| try_to_smallint | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'smallint') THEN CAST(concat(value) AS SMALLINT) END` |  |
| try_to_timestamp | conversion | scalar | overridden | `CASE WHEN pg_input_is_valid(value, 'timestamp') THEN CAST(concat(value) AS TIMESTAMP) END` |  |
| unnest | list | source | overridden | `unnest(list)` |  |
| upper | string | scalar | standard |  |  |
| var_pop | aggregate | aggregate | standard |  |  |
| var_samp | aggregate | aggregate | standard |  |  |
| week | datetime | scalar | overridden | `EXTRACT(WEEK FROM value)` |  |
| week_begin | datetime | scalar | standard |  |  |
| week_end | datetime | scalar | overridden | `CAST(date_trunc('week', value) + INTERVAL '6 days' AS DATE)` |  |
| year | datetime | scalar | overridden | `EXTRACT(YEAR FROM value)` |  |
| year_add | datetime | scalar | overridden | `(value + n * INTERVAL '1 year')` |  |
| year_begin | datetime | scalar | standard |  |  |
| year_end | datetime | scalar | overridden | `CAST(date_trunc('year', value) + INTERVAL '1 year - 1 day' AS DATE)` |  |
| year_month | datetime | scalar | overridden | `CAST(EXTRACT(YEAR FROM value) * 100 + EXTRACT(MONTH FROM value) AS INTEGER)` |  |
| years_between | datetime | scalar | standard |  |  |
