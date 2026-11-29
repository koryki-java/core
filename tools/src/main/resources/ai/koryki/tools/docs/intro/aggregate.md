
Sixteen functions that turn many rows into one: `count`, `count_distinct`, `sum`, `avg`, `min`,
`max`, `string_agg`, `median`, `quantile_cont`, `quantile_disc`, the spread functions `stddev_samp`,
`stddev_pop`, `var_samp` and `var_pop`, and the approximate `approx_count_distinct` and
`approx_percentile`. You never write `GROUP BY` — using one
of these in a projection is what makes the query grouped, and the columns you also fetch become the
grouping key.

## count() and count(x) ask different questions

`count()` counts **rows**. `count(x)` counts the rows where *x* is not blank, which is how you ask
"how many orders actually have a shipping date". The two differ exactly by the blanks, and that is
usually the point of writing the second one.

    count()                 →  830
    count(o.shipped_date)   →  809   -- 21 orders never shipped

`count()` becomes `COUNT(*)`, not `count()`. Only DuckDB, SQLite and Trino accept the empty
parentheses; PostgreSQL, SQL Server, MariaDB, Oracle and Snowflake reject them outright with *"must
be used to call a parameterless aggregate function"*. That the reference dialect is one of the three
permissive ones is why it went unnoticed for a while.

`count_distinct(x)` is its own name rather than a modifier on `count`, because `DISTINCT` inside a
function call is SQL syntax that not every engine allows in every position — see the window note
below.

## Counting different rows takes the whole key

`count_distinct` also takes **several** values, and then counts how many different *combinations*
there are. That exists because a row is not always identified by one column — naming the entity
counts order **lines**:

    FIND order_details od FETCH count_distinct(od) n

| what you write | what it counts | |
|---|---|---|
| `count_distinct(od)` | order lines | 2155 |
| `count_distinct(od.order_id)` | orders | 830 |

An order line is identified by order **and** product together. Both are legitimate questions; they
are just different ones, and writing the entity asks the first.

Engines disagree about how to spell it, and koryki hides that:

| | rendered as |
|---|---|
| DuckDB, PostgreSQL, Trino | `COUNT(DISTINCT (a, b))` |
| MariaDB, Snowflake | `COUNT(DISTINCT a, b)` |
| Oracle, SQL Server, SQLite | refused — the engine has neither form |

Where it is refused, the message names the way out: concatenate the values yourself.

    FIND order_details od FETCH count_distinct(concat(od.order_id, '#', od.product_id)) n

**Choose that separator carefully, and do not omit it.** Without one, `(1, 23)` and `(12, 3)` both
become `123` and count as the same combination; with one that occurs in the data, the same collision
comes back for the rows that contain it. koryki does not pick the separator for you precisely
because no character can be guaranteed absent from your values — that decision has to be yours.

## sum keeps the type, avg does not

`sum`, `min` and `max` return whatever the argument was: a sum of integers is an integer, a sum of
money is money. `avg` always comes back fractional, because an average of whole numbers usually
isn't one.

That distinction is worth stating because an engine can disagree: Trino used to return the average
of a `DECIMAL(10,2)` column as `DECIMAL(10,2)` as well, so the mean of three prices came out
`11.92` where every other engine said `11.916667`. The average of money is not money, and it is
levelled now.

## string_agg needs its separator

    string_agg(o.ship_city, ', ')

There is no default — the separator is a required argument, because the engines disagree on what a
missing one means. Each spells the function differently (`GROUP_CONCAT`, `LISTAGG`,
`array_join(array_agg(…))`), which is invisible until you try to use it as a window function.

## Not every aggregate can be a window function

`string_agg` has no `OVER` form on MariaDB, SQL Server, Oracle, Snowflake or Trino, and
`count_distinct` has none on MariaDB, SQL Server, PostgreSQL or SQLite. DuckDB is the only engine
that allows both. Where the engine cannot, the query is refused before it runs, with a message
naming the function and pointing at it — not a driver error after the fact.

## median and the quantile functions are not everywhere

`median`, `quantile_cont` and `quantile_disc` read the *sorted* values rather than reduce them
arithmetically, which not every engine can express as a plain aggregate. DuckDB, PostgreSQL, Oracle
and Snowflake support all three natively; MariaDB, SQLite, SQL Server and Trino refuse them
outright, with a message naming the function, before the query ever runs.

`quantile_cont(fraction, x)` interpolates between the two nearest sorted values when *fraction*
falls between them, so the result need not be one of the inputs — `quantile_cont(0.5, x)` is
`median(x)`. `quantile_disc(fraction, x)` never interpolates: the result is always one of the
actual input values, which is also why it, alone among the three, keeps its argument's own type
rather than always coming back fractional.

## Spread and approximation

`stddev_samp` and `var_samp` divide by one less than the number of values, for a sample;
`stddev_pop` and `var_pop` divide by the number of values, for rows that are everything there is.
All four come back fractional whatever the input, and a sample of one value is blank. SQLite has
none of them.

`approx_count_distinct(x)` and `approx_percentile(x, fraction)` trade exactness for speed with a
sketch: cheaper than `count_distinct` and `quantile_cont` on a large table, typically within a few
percent. Which sketch is the engine's own, so the same query can give slightly different numbers on
another database. PostgreSQL, MariaDB and SQLite have neither approximate function; the query is
refused before it runs, with a message naming the function.
