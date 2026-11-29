---
menuTitle: "DuckDB"
parent: "FUNCTIONS"
order: 21
---

<!-- Generated from the function catalog — do not edit. Delete this file and re-run the tests to regenerate. -->

# Function support: duckdb

What is specific to duckdb: the rendering column is filled in only where this dialect departs from the standard one. The canonical form, and the SQL every dialect generates for a sample query, are on the function pages.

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
| approx_count_distinct | aggregate | aggregate | standard |  |  |
| approx_percentile | aggregate | aggregate | overridden | `approx_quantile(CAST(value AS DOUBLE), fraction)` |  |
| ascii | string | scalar | standard |  |  |
| asin | math | scalar | standard |  |  |
| at_zone | datetime | scalar | standard |  |  |
| atan | math | scalar | standard |  |  |
| atan2 | math | scalar | standard |  |  |
| avg | aggregate | aggregate | standard |  |  |
| bit_and | other | aggregate | native | `bit_and(…)` |  |
| bit_count | other | scalar | native | `bit_count(…)` |  |
| bit_length | string | scalar | standard |  |  |
| bit_or | other | aggregate | native | `bit_or(…)` |  |
| bit_xor | other | aggregate | native | `bit_xor(…)` |  |
| calendar_distance | datetime | scalar | standard |  |  |
| case | conditional | scalar | standard |  |  |
| ceil | math | scalar | standard |  |  |
| char_length | string | scalar | standard |  |  |
| chr | string | scalar | standard |  |  |
| clock_now | datetime | scalar | standard |  |  |
| coalesce | conditional | scalar | standard |  |  |
| concat | string | scalar | standard |  |  |
| concat_ws | string | scalar | standard |  |  |
| contains | string | scalar | standard |  |  |
| cos | math | scalar | standard |  |  |
| count | aggregate | aggregate | standard |  |  |
| count_distinct | aggregate | aggregate | standard |  |  |
| cume_dist | window | window | standard |  |  |
| date_trunc | datetime | scalar | standard |  |  |
| day | datetime | scalar | standard |  |  |
| day_add | datetime | scalar | standard |  |  |
| day_begin | datetime | scalar | standard |  |  |
| dayofweek | datetime | scalar | overridden | `isodow(value)` |  |
| dayofyear | datetime | scalar | standard |  |  |
| days_between | datetime | scalar | standard |  |  |
| degrees | math | scalar | standard |  |  |
| dense_rank | window | window | standard |  |  |
| divide | arithmetic | scalar | standard |  |  |
| ends_with | string | scalar | standard |  |  |
| exp | math | scalar | standard |  |  |
| first_value | window | window | standard |  |  |
| floor | math | scalar | standard |  |  |
| greatest | math | scalar | standard |  |  |
| hour | datetime | scalar | standard |  |  |
| hour_begin | datetime | scalar | standard |  |  |
| initcap | string | scalar | unsupported | `—` |  |
| lag | window | window | standard |  |  |
| last_value | window | window | standard |  |  |
| lead | window | window | standard |  |  |
| least | math | scalar | standard |  |  |
| left | string | scalar | standard |  |  |
| list | list | scalar | overridden | `list_value(value)`<br>`[value]` |  |
| list_agg | aggregate | aggregate | overridden | `list(value) FILTER (WHERE value IS NOT NULL)` |  |
| list_all | lambda | scalar | overridden | `list_all(…) — dialect-specific rendering` |  |
| list_any | lambda | scalar | overridden | `list_any(…) — dialect-specific rendering` |  |
| list_avg | list | scalar | overridden | `list_avg(list)` |  |
| list_concat | list | scalar | overridden | `CASE WHEN list IS NULL AND other IS NULL THEN NULL ELSE list_concat(list, other) END` |  |
| list_contains | list | scalar | overridden | `list_contains(list, value)` |  |
| list_distinct | list | scalar | overridden | `list_sort(list_distinct(list), 'ASC', 'NULLS LAST')` |  |
| list_filter | lambda | scalar | overridden | `list_filter(list, function)` |  |
| list_max | list | scalar | overridden | `list_max(list)` |  |
| list_min | list | scalar | overridden | `list_min(list)` |  |
| list_reduce | lambda | scalar | overridden | `list_reduce(list, function)` |  |
| list_size | list | scalar | overridden | `len(list)` |  |
| list_sort | list | scalar | overridden | `list_sort(…) — dialect-specific rendering` |  |
| list_sum | list | scalar | overridden | `list_sum(list)` |  |
| list_transform | lambda | scalar | overridden | `list_transform(list, function)` |  |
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
| median | aggregate | aggregate | standard |  |  |
| min | aggregate | aggregate | standard |  |  |
| minus | arithmetic | scalar | standard |  |  |
| minute | datetime | scalar | standard |  |  |
| minute_begin | datetime | scalar | standard |  |  |
| mod | math | scalar | standard |  |  |
| month | datetime | scalar | standard |  |  |
| month_add | datetime | scalar | standard |  |  |
| month_begin | datetime | scalar | standard |  |  |
| month_end | datetime | scalar | standard |  |  |
| months_between | datetime | scalar | standard |  |  |
| multiply | arithmetic | scalar | standard |  |  |
| negate | arithmetic | scalar | standard |  |  |
| now | datetime | scalar | standard |  |  |
| nth_value | window | window | standard |  |  |
| ntile | window | window | standard |  |  |
| nullif | conditional | scalar | standard |  |  |
| octet_length | string | scalar | overridden | `octet_length(encode(string))` |  |
| overlay | string | scalar | overridden | `overlay(…) — dialect-specific rendering` |  |
| parse_date | datetime | scalar | overridden | `parse_date(…) — dialect-specific rendering` |  |
| parse_time | datetime | scalar | overridden | `parse_time(…) — dialect-specific rendering` |  |
| parse_timestamp | datetime | scalar | overridden | `parse_timestamp(…) — dialect-specific rendering` |  |
| percent_rank | window | window | standard |  |  |
| pi | math | scalar | standard |  |  |
| position | string | scalar | standard |  |  |
| power | math | scalar | standard |  |  |
| printf | other | scalar | native | `printf(…)` |  |
| quantile_cont | aggregate | aggregate | standard |  | results differ |
| quantile_disc | aggregate | aggregate | standard |  |  |
| quarter | datetime | scalar | standard |  |  |
| quarter_begin | datetime | scalar | standard |  |  |
| quarter_end | datetime | scalar | standard |  |  |
| radians | math | scalar | standard |  |  |
| random | math | scalar | standard |  |  |
| rank | window | window | standard |  |  |
| regexp_count | pattern_matching | scalar | overridden | `regexp_count(…) — dialect-specific rendering` |  |
| regexp_like | pattern_matching | scalar | overridden | `regexp_matches(string, pattern, flags)` |  |
| regexp_replace | pattern_matching | scalar | overridden | `regexp_replace(string, pattern, replacement, 'g')` |  |
| regexp_substr | pattern_matching | scalar | overridden | `regexp_extract(string, pattern)` |  |
| repeat | string | scalar | standard |  |  |
| replace | string | scalar | standard |  |  |
| reverse | string | scalar | standard |  |  |
| right | string | scalar | standard |  |  |
| round | math | scalar | standard |  |  |
| row_number | window | window | standard |  |  |
| rpad | string | scalar | standard |  |  |
| rtrim | string | scalar | standard |  |  |
| second | datetime | scalar | standard |  |  |
| sha256 | other | scalar | native | `sha256(…)` |  |
| sign | math | scalar | standard |  |  |
| sin | math | scalar | standard |  |  |
| split | other | scalar | native | `split(…)` |  |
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
| to_boolean | conversion | scalar | standard |  |  |
| to_char | formatting | scalar | overridden | `to_char(…) — dialect-specific rendering` |  |
| to_date | conversion | scalar | overridden | `CAST(value AS DATE)`<br>`to_date(…) — dialect-specific rendering`<br>`MAKE_DATE(year, month, day)` |  |
| to_decimal | conversion | scalar | standard |  |  |
| to_double | conversion | scalar | standard |  |  |
| to_float | conversion | scalar | standard |  |  |
| to_hex | string | scalar | standard |  |  |
| to_integer | conversion | scalar | standard |  |  |
| to_interval | other | scalar | native | `to_interval(…) — dialect-specific rendering`<br>`to_years(years) + to_months(months) + to_days(days) + to_hours(hours) + to_minutes(minutes) + to_seconds(seconds)` |  |
| to_number | formatting | scalar | unsupported | `—` |  |
| to_smallint | conversion | scalar | standard |  |  |
| to_text | conversion | scalar | standard |  |  |
| to_time | conversion | scalar | overridden | `CAST(value AS TIME)`<br>`to_time(…) — dialect-specific rendering`<br>`MAKE_TIME(hour, minute, second::DOUBLE)` |  |
| to_timestamp | conversion | scalar | overridden | `CAST(value AS TIMESTAMP)`<br>`to_timestamp(…) — dialect-specific rendering`<br>`to_timestamp(…) — dialect-specific rendering`<br>`MAKE_TIMESTAMP(year, month, day, hour, minute, second)`<br>`timezone(tz, MAKE_TIMESTAMP(year, month, day, hour, minute, second)::TIMESTAMPTZ)` |  |
| to_utc | datetime | scalar | standard |  |  |
| to_varchar | conversion | scalar | standard |  |  |
| today | datetime | scalar | overridden | `today()` |  |
| translate | string | scalar | standard |  |  |
| trim | string | scalar | standard |  |  |
| trunc | math | scalar | standard |  |  |
| truncate | other | scalar | native | `trunc(value)` |  |
| try_to_bigint | conversion | scalar | standard |  |  |
| try_to_date | conversion | scalar | standard |  |  |
| try_to_decimal | conversion | scalar | standard |  |  |
| try_to_double | conversion | scalar | standard |  |  |
| try_to_float | conversion | scalar | standard |  |  |
| try_to_integer | conversion | scalar | standard |  |  |
| try_to_smallint | conversion | scalar | standard |  |  |
| try_to_timestamp | conversion | scalar | standard |  |  |
| unnest | list | source | overridden | `unnest(list)` |  |
| upper | string | scalar | standard |  |  |
| var_pop | aggregate | aggregate | standard |  |  |
| var_samp | aggregate | aggregate | standard |  |  |
| week | datetime | scalar | standard |  |  |
| week_begin | datetime | scalar | standard |  |  |
| week_end | datetime | scalar | standard |  |  |
| year | datetime | scalar | standard |  |  |
| year_add | datetime | scalar | standard |  |  |
| year_begin | datetime | scalar | standard |  |  |
| year_end | datetime | scalar | standard |  |  |
| year_month | datetime | scalar | standard |  |  |
| years_between | datetime | scalar | standard |  |  |
