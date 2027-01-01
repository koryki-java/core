---
menuTitle: "Window Functions"
parent: "FUNCTIONS"
order: 12
---

<!-- Generated from the function catalog — do not edit. Delete this file and re-run the tests to regenerate. -->

# Window Functions

Eleven functions that answer "where does this row sit among those rows" and "what is in the other
rows": `row_number`, `rank`, `dense_rank`, `percent_rank`, `cume_dist`, `ntile`, `lag`, `lead`,
`first_value`, `last_value` and `nth_value`. Unlike an aggregate, a window function
leaves the rows alone — every row keeps its identity and gains an answer about its neighbours.

## The OVER clause says which rows, and in what order

    rank() OVER (PARTITION c.category_name ORDER p.unit_price DESC)

`PARTITION` splits the rows into groups the function is computed within; `ORDER` fixes the sequence
inside each group. KQL writes both without `BY`, matching how the rest of the language reads.

**Ranking without an order is refused.** `rank()` with nothing to rank by would give an arbitrary
answer that changes between runs, so the query is rejected with a message saying so, rather than
answered. `percent_rank`, `cume_dist`, `ntile`, `lag`, `lead`, `first_value`, `last_value` and
`nth_value` carry the same requirement. The one deliberate exception is `row_number`: numbering the
rows of an unordered partition is a legitimate thing to ask for.

**Rows without a value come last**, for `ASC` and for `DESC`, on every engine: a ranking by revenue
does not begin with what has no revenue. `ASC_NULLS_FIRST` and `DESC_NULLS_FIRST` put them first.
Like `ASC` and `DESC`, they are said of the last expression of `ORDER`.

**`first_value`, `last_value` and `nth_value` read the whole partition.** Every row of a partition gets the same answer, on every engine: the call says the frame out loud where an engine's default would stop at the current row. SQL Server has no `nth_value`.

Aggregates take an `OVER` clause too — `sum(...) OVER (...)` is a running total, and that is where
most window queries actually start. Two of them cannot on every engine; the *Aggregate Functions*
page says which.

## Frames narrow the window further

    avg(p.unit_price) OVER (PARTITION c.category_name ORDER p.unit_price
                            ROWS BETWEEN 1 PRECEDING AND 1 FOLLOWING)

Without a frame the function sees the whole partition. `ROWS BETWEEN` restricts it to a sliding
span around the current row — the example above is a three-row moving average. The bounds are
`UNBOUNDED PRECEDING`, `n PRECEDING`, `CURRENT ROW`, `n FOLLOWING` and `UNBOUNDED FOLLOWING`, and
`0 PRECEDING` is a real bound meaning the current row alone, not an absent one.

## lag and lead reach across rows

`lag(x)` is the value of *x* one row back in the ordering, `lead(x)` one row forward — the way to
compare a row with its predecessor without joining the table to itself. Both take an optional
offset, and the first (or last) row of each partition has no neighbour, so the result there is
blank unless you supply a default.

## The ordering has to be total, or the answer is not reproducible

This is the trap that survives all the syntax. If two rows tie on the `ORDER` expression, nothing
decides which comes first, and each engine — sometimes each run — may choose differently. A
`row_number` over a tied ordering is stable in appearance and arbitrary in fact. Order by something
unique, or add a tiebreaker column, whenever the numbering itself is the answer.

## row_number

`row_number()` → BIGINT

Position of the row within its window, counting from 1. Ties are numbered arbitrarily — use `rank` if equal values should share a number.

Sample query:

```kql
// row_number: number each customer's orders from their earliest, without collapsing any rows.
FIND customers c, orders o
FILTER c.country = 'France'
FETCH c.customer_id, o.order_id, row_number() OVER (PARTITION c.customer_id ORDER o.order_id) nth
```

### Generated SQL

**all dialects**

```sql
-- row_number: number each customer's orders from their earliest, without collapsing any rows.
SELECT
  c.customer_id
, o.order_id
, row_number() OVER (PARTITION BY c.customer_id ORDER BY o.order_id) AS nth
FROM
 customers c
  INNER JOIN orders o ON
   c.customer_id = o.customer_id
WHERE
  c.country = 'France'
```


## rank

`rank()` → BIGINT

Position of the row by the window's ordering, where equal values share a rank and the next rank skips ahead: 1, 2, 2, 4.

Sample query:

```kql
// rank: position by freight, heaviest first. Equal freights share a rank and the next one skips.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, rank() OVER (ORDER o.freight DESC) freight_rank
```

### Generated SQL

**duckdb · mssql · mariadb · sqlite · trino**

```sql
-- rank: position by freight, heaviest first. Equal freights share a rank and the next one skips.
SELECT
  o.order_id
, o.freight
, rank() OVER ( ORDER BY o.freight DESC) AS freight_rank
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| oracle · snowflake · postgresql | `, rank() OVER ( ORDER BY o.freight DESC NULLS LAST) AS freight_rank` |


## dense_rank

`dense_rank()` → BIGINT

Like `rank`, but without gaps after a tie: 1, 2, 2, 3.

Sample query:

```kql
// dense_rank: like rank, but the numbering has no gaps after a tie.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, dense_rank() OVER (ORDER o.freight DESC) freight_rank
```

### Generated SQL

**duckdb · mssql · mariadb · sqlite · trino**

```sql
-- dense_rank: like rank, but the numbering has no gaps after a tie.
SELECT
  o.order_id
, o.freight
, dense_rank() OVER ( ORDER BY o.freight DESC) AS freight_rank
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| oracle · snowflake · postgresql | `, dense_rank() OVER ( ORDER BY o.freight DESC NULLS LAST) AS freight_rank` |


## percent_rank

`percent_rank()` → FLOAT

Where the row sits along the window, from 0 (the first row) to 1 (the last): `(rank - 1) / (rows in the window - 1)`. A single-row window is 0, not an undefined division. Unlike `rank`, ties still share the same value, but the scale runs 0 to 1 rather than counting positions.

Sample query:

```kql
// percent_rank: where each order's freight sits between the lightest (0) and the heaviest (1) shipped to France.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, percent_rank() OVER (ORDER o.freight) freight_percentile
```

### Generated SQL

**duckdb · oracle · postgresql · trino**

```sql
-- percent_rank: where each order's freight sits between the lightest (0) and the heaviest (1) shipped to France.
SELECT
  o.order_id
, o.freight
, percent_rank() OVER ( ORDER BY o.freight) AS freight_percentile
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| mssql · mariadb | `, percent_rank() OVER ( ORDER BY CASE WHEN o.freight IS NULL THEN 1 ELSE 0 END, o.freight) AS freight_percentile` |
| snowflake · sqlite | `, percent_rank() OVER ( ORDER BY o.freight NULLS LAST) AS freight_percentile` |


## cume_dist

`cume_dist()` → FLOAT

The share of rows of the window that come at or before this one in the window's ordering, from just above 0 to 1. Ties share a value, the one of the last of them: unlike `percent_rank`, the first row is not 0.

Sample query:

```kql
// cume_dist: the share of orders to France that were no heavier in freight than this one.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, round(cume_dist() OVER (ORDER o.freight), 4) freight_share
```

### Generated SQL

**duckdb · oracle · trino**

```sql
-- cume_dist: the share of orders to France that were no heavier in freight than this one.
SELECT
  o.order_id
, o.freight
, round(cume_dist() OVER ( ORDER BY o.freight), 4) AS freight_share
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| mssql · mariadb | `, round(cume_dist() OVER ( ORDER BY CASE WHEN o.freight IS NULL THEN 1 ELSE 0 END, o.freight), 4) AS freight_share` |
| snowflake · sqlite | `, round(cume_dist() OVER ( ORDER BY o.freight NULLS LAST), 4) AS freight_share` |
| postgresql | `, round(CAST(cume_dist() OVER ( ORDER BY o.freight) AS numeric), 4) AS freight_share` |


## first_value

`first_value(value: any)` → argument-dependent

The value of the first row of the partition in the window's ordering. Every row of a partition gets the same value.

Operands: any type.

Sample query:

```kql
// first_value: the lightest freight shipped to France, next to each order.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, first_value(o.freight) OVER (ORDER o.freight, o.order_id) lightest
```

### Generated SQL

**duckdb · oracle · postgresql · trino**

```sql
-- first_value: the lightest freight shipped to France, next to each order.
SELECT
  o.order_id
, o.freight
, first_value(o.freight) OVER ( ORDER BY o.freight, o.order_id) AS lightest
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| mssql · mariadb | `, first_value(o.freight) OVER ( ORDER BY CASE WHEN o.freight IS NULL THEN 1 ELSE 0 END, o.freight, o.order_id) AS lightest` |
| snowflake · sqlite | `, first_value(o.freight) OVER ( ORDER BY o.freight NULLS LAST, o.order_id) AS lightest` |


## last_value

`last_value(value: any)` → argument-dependent

The value of the last row of the partition in the window's ordering. The call reads the whole partition, not the rows up to the current one, so every row of a partition gets the same value.

Operands: any type.

Sample query:

```kql
// last_value: the heaviest freight shipped to France, next to each order.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, last_value(o.freight) OVER (ORDER o.freight, o.order_id) heaviest
```

### Generated SQL

**duckdb · oracle · postgresql · trino**

```sql
-- last_value: the heaviest freight shipped to France, next to each order.
SELECT
  o.order_id
, o.freight
, last_value(o.freight) OVER ( ORDER BY o.freight, o.order_id ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS heaviest
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| mssql · mariadb | `, last_value(o.freight) OVER ( ORDER BY CASE WHEN o.freight IS NULL THEN 1 ELSE 0 END, o.freight, o.order_id ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS heaviest` |
| snowflake · sqlite | `, last_value(o.freight) OVER ( ORDER BY o.freight NULLS LAST, o.order_id ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS heaviest` |


## nth_value

`nth_value(value: any, n: numeric)` → argument-dependent

The value of the *n*-th row of the partition in the window's ordering, counting from 1, blank when the partition has fewer rows. The call reads the whole partition, so every row of it gets the same value.

| Argument | Type | Description |
|---|---|---|
| value | any | the value to read |
| n | numeric | which row of the frame, counting from 1 |

Sample query:

```kql
// nth_value: the second lightest freight shipped to France, next to each order.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, nth_value(o.freight, 2) OVER (ORDER o.freight, o.order_id) second_lightest
```

### Generated SQL

**duckdb · oracle · postgresql · trino**

```sql
-- nth_value: the second lightest freight shipped to France, next to each order.
SELECT
  o.order_id
, o.freight
, nth_value(o.freight, 2) OVER ( ORDER BY o.freight, o.order_id ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS second_lightest
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| snowflake · sqlite | `, nth_value(o.freight, 2) OVER ( ORDER BY o.freight NULLS LAST, o.order_id ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS second_lightest` |
| mariadb | `, nth_value(o.freight, 2) OVER ( ORDER BY CASE WHEN o.freight IS NULL THEN 1 ELSE 0 END, o.freight, o.order_id ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS second_lightest` |

Unsupported: **mssql**


## ntile

`ntile(buckets: numeric)` → BIGINT

Splits the window's rows into *buckets* groups of near-equal size and returns which group the row falls in — quartiles with `ntile(4)`.

| Argument | Type | Description |
|---|---|---|
| buckets | numeric | how many groups to divide the rows into |

Sample query:

```kql
// ntile: split the orders into four groups of near-equal size by freight — quartiles.
FIND orders o
FILTER o.ship_country = 'France'
FETCH o.order_id, o.freight, ntile(4) OVER (ORDER o.freight) quartile
```

### Generated SQL

**duckdb · oracle · postgresql · trino**

```sql
-- ntile: split the orders into four groups of near-equal size by freight — quartiles.
SELECT
  o.order_id
, o.freight
, ntile(4) OVER ( ORDER BY o.freight) AS quartile
FROM
 orders o
WHERE
  o.ship_country = 'France'
```

The remaining dialects differ only in this expression:

| Dialect | Expression |
|---|---|
| mssql · mariadb | `, ntile(4) OVER ( ORDER BY CASE WHEN o.freight IS NULL THEN 1 ELSE 0 END, o.freight) AS quartile` |
| snowflake · sqlite | `, ntile(4) OVER ( ORDER BY o.freight NULLS LAST) AS quartile` |


## lag

`lag(value: any [, offset: numeric] [, default: any])` → argument-dependent

The value from an earlier row of the window — the previous month's figure, say, for comparing against this one.

| Argument | Type | Description |
|---|---|---|
| value | any | the value to read from an earlier row |
| offset | numeric *(optional)* | how many rows back to look; 1 (the previous row) by default |
| default | any *(optional)* | value to use when there is no such row; null by default |

Sample query:

```kql
// lag: each order alongside the previous order's freight for the same customer — the shape behind
// "compare with the period before".
FIND customers c, orders o
FILTER c.country = 'France'
FETCH c.customer_id, o.order_id, o.freight, lag(o.freight) OVER (PARTITION c.customer_id ORDER o.order_id) previous_freight
```

### Generated SQL

**all dialects**

```sql
-- lag: each order alongside the previous order's freight for the same customer — the shape behind
-- "compare with the period before".
SELECT
  c.customer_id
, o.order_id
, o.freight
, lag(o.freight) OVER (PARTITION BY c.customer_id ORDER BY o.order_id) AS previous_freight
FROM
 customers c
  INNER JOIN orders o ON
   c.customer_id = o.customer_id
WHERE
  c.country = 'France'
```


## lead

`lead(value: any [, offset: numeric] [, default: any])` → argument-dependent

The value from a later row of the window — the mirror of `lag`.

| Argument | Type | Description |
|---|---|---|
| value | any | the value to read from a later row |
| offset | numeric *(optional)* | how many rows forward to look; 1 (the next row) by default |
| default | any *(optional)* | value to use when there is no such row; null by default |

Sample query:

```kql
// lead: the mirror of lag — the next order's freight for the same customer.
FIND customers c, orders o
FILTER c.country = 'France'
FETCH c.customer_id, o.order_id, o.freight, lead(o.freight) OVER (PARTITION c.customer_id ORDER o.order_id) next_freight
```

### Generated SQL

**all dialects**

```sql
-- lead: the mirror of lag — the next order's freight for the same customer.
SELECT
  c.customer_id
, o.order_id
, o.freight
, lead(o.freight) OVER (PARTITION BY c.customer_id ORDER BY o.order_id) AS next_freight
FROM
 customers c
  INNER JOIN orders o ON
   c.customer_id = o.customer_id
WHERE
  c.country = 'France'
```

