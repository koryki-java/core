# KQL by example — northwind

Read this before writing your first query. KQL is **not** SQL. It has no `SELECT`, no `FROM`, no
`WHERE`, no `JOIN … ON`, no `GROUP BY`, no `HAVING`, no `ORDER BY`. Writing those is the single most
common failure, and it fails at the first token.

Every query below is checked by the build against this database. They are correct — copy their shape.

## The shape

    FIND    <what to look at, and how it is linked>
    FILTER  <one logical expression>          (optional)
    FETCH   <the result columns>
    LIMIT   <n>                               (optional)

`FIND` replaces `FROM` **and** `JOIN`. `FILTER` replaces `WHERE` **and** `HAVING`. `FETCH` replaces
`SELECT` **and** `GROUP BY` **and** `ORDER BY`.

## Eight habits to unlearn

**1. No SELECT.** The result columns come last, not first.

```kql-invalid
SELECT c.company_name FROM customers c
```

```kql
FIND customers c
FETCH c.company_name
```

**2. No JOIN, and no join condition.** The link between two entities is already known. You name the
entity and give it an alias; koryki finds the columns.

```kql-invalid
FIND customers c JOIN orders o ON c.customer_id = o.customer_id
FETCH c.company_name
```

```kql
FIND customers c, c orders o
FETCH c.company_name
```

**3. No WHERE.** The clause is called `FILTER`.

```kql-invalid
FIND customers c WHERE c.country = 'Germany' FETCH c.company_name
```

```kql
FIND customers c
FILTER c.country = 'Germany'
FETCH c.company_name
```

**4. No GROUP BY.** Grouping is inferred: put an aggregate next to a plain column in `FETCH` and the
plain column becomes the grouping key.

```kql-invalid
FIND customers c, c orders o
FETCH c.company_name, count(o) GROUP BY c.company_name
```

```kql
FIND customers c, c orders o
FETCH c.company_name, count(o)
```

**5. Count the alias, not a star.** `count(*)` does not exist. `count(o)` counts the linked entity
itself, which is what you almost always mean.

```kql-invalid
FIND customers c, c orders o
FETCH c.company_name, count(*)
```

```kql
FIND customers c, c orders o
FETCH c.company_name, count(o)
```

**6. No HAVING.** A condition on an aggregate goes in the same `FILTER` as everything else; koryki
decides for itself what becomes `WHERE` and what becomes `HAVING`.

```kql
FIND customers c, c orders o
FILTER count(o) > 10 AND o.order_date BETWEEN "1997-01-01" AND "1997-12-31"
FETCH c.company_name, count(o) DESC
```

**7. Two kinds of quotes, and they mean different things.** Text is `'single'`. Dates, times and
timestamps are `"double"` — the type is read off the format, there is no `DATE` keyword.

```kql
FIND orders o
FILTER o.ship_country = 'Germany' AND o.order_date > "1997-01-01"
FETCH o.order_id, o.order_date
```

**8. No ORDER BY.** `ASC` / `DESC` hang off the `FETCH` expression they sort by.

```kql-invalid
FIND products p FETCH p.product_name ORDER BY p.product_name
```

```kql
FIND products p
FETCH p.product_name ASC
```

## Examples

### List every product name

```kql
FIND products p
FETCH p.product_name
```

### The ten most expensive products

Sorting is a suffix on the `FETCH` expression: `ASC` or `DESC`. `LIMIT` closes the query.

```kql
FIND products p
FETCH p.product_name, p.unit_price DESC
LIMIT 10
```

### Customers in Germany

```kql
FIND customers c
FILTER c.country = 'Germany'
FETCH c.company_name, c.city
```

### Customers whose name starts with "A"

Prefer this over `=` on a text column: lowercase the column and match with `LIKE`. `%` stands for
any run of characters, `_` for exactly one.

```kql
FIND customers c
FILTER lower(c.company_name) LIKE 'a%'
FETCH c.company_name
```

### Orders placed in 1997

```kql
FIND orders o
FILTER o.order_date BETWEEN "1997-01-01" AND "1997-12-31"
FETCH o.order_id, o.order_date
```

### Orders placed in the last 30 days

`30d` is a duration literal. A bare `30` is a validation error here — a number never combines with a
date. Units combine freely: `2h30min`, `1y2mo15d`.

```kql
FIND orders o
FILTER o.order_date >= now() - 30d
FETCH o.order_id, o.order_date
```

### How many orders does each customer have?

```kql
FIND customers c, c orders o
FETCH c.company_name, count(o) DESC
```

### … including customers that have none

A `+` on one end of a link makes it optional — this is the outer join. Without it, customers without
orders drop out of the result entirely.

```kql
FIND customers c, c+orders o
FETCH c.company_name, count(o) DESC
```

### Customers who never ordered anything

Ask whether a linked entity exists. Do **not** reach for `ISNULL` — that asks about a column, and
the question is about a missing row.

```kql
FIND customers c
FILTER NOT EXISTS (c orders o)
FETCH c.company_name, c.contact_name
```

### Customers with no order in 2023

`EXISTS` takes its own `FILTER`, so the absence can be narrowed to a period.

```kql
FIND customers c
FILTER NOT EXISTS (c orders o FILTER o.order_date BETWEEN "2023-01-01" AND "2023-12-31")
FETCH c.company_name, c.contact_name
```

### Revenue per product category

Four entities, chained link by link. Each link names the previous alias, the next entity and its new
alias. An expression in `FETCH` can be given a header, here `revenue`.

```kql
FIND orders o, o order_details od, od products p, p categories cat
FETCH cat.category_name, sum(od.unit_price * od.quantity) revenue DESC
```

### Revenue per category in 1997, best three

```kql
FIND orders o, o order_details od, od products p, p categories cat
FILTER o.order_date BETWEEN "1997-01-01" AND "1997-12-31"
FETCH cat.category_name, sum(od.unit_price * od.quantity) revenue DESC
LIMIT 3
```

### Which employee handled which order, and for whom?

When more than one link connects two entities, the anonymous form is ambiguous and you must name the
link with `VIA`. The description of the database lists the link names.

```kql
FIND orders o, o customers c, o employees e
FETCH o.order_date, c.company_name, e.first_name, e.last_name
```

### Every employee with their manager

The link points at the same entity twice, so it is named — and `+` keeps the employees who have no
manager.

```kql
FIND employees e, e VIA reports_to + employees boss
FETCH e.last_name, boss.last_name manager
```

### Products more expensive than average

A whole query may stand where a value is expected — self-contained, or correlated to the outer
query's own aliases, exactly like a correlated subquery in SQL:

```kql
FIND products p
FILTER p.unit_price > (FIND products p2 FETCH avg(p2.unit_price))
FETCH p.product_name, p.unit_price DESC
```

```kql
FIND products p, p categories cat
FILTER p.unit_price > (
    FIND products p2, p2 categories cat2
    FILTER cat2.category_name = cat.category_name
    FETCH avg(p2.unit_price)
)
FETCH p.product_name
```

For a comparison against a value computed **per group**, a query-block usually reads better and
runs once per group instead of once per row — see below.

### Customers who have ever ordered

`IN` takes a nested query too. It is the readable way to test membership in a set of keys.

```kql
FIND customers c
FILTER c.customer_id IN (FIND customers c2, c2 orders o2 FETCH c2.customer_id)
FETCH c.company_name
```

### Reusing a result: the average price per category

A `WITH` block is a named query you can then link to like any entity — this is how you compare a row
against a value computed per group.

```kql
WITH avgprice AS (
    FIND products p2, p2 categories c2
    FETCH c2.category_name cname, avg(p2.unit_price) avgp
)
FIND products p, p categories c, c avgprice a
FETCH p.product_name, p.unit_price, a.avgp
```

### All cities a customer ever shipped to, as one line

`string_agg` is an aggregate like `count`, so it triggers the same grouping.

```kql
FIND customers c, c orders o
FETCH c.company_name, string_agg(o.ship_city, ', ')
```

### Orders that took more than a week to ship

```kql
FIND orders o
FILTER days_between(o.order_date, o.shipped_date) > 7
FETCH o.order_id, o.order_date, o.shipped_date, days_between(o.order_date, o.shipped_date) days DESC
```

### Contacts starting with "a" or "b", but not "ab"

Whole result sets combine with `UNION`, `UNIONALL`, `INTERSECT` and `MINUS`. Every part is a full
query, and the column headers must line up.

```kql
FIND customers c1
FILTER lower(c1.contact_name) LIKE 'a%'
FETCH c1.contact_name cn
UNION
FIND customers c2
FILTER lower(c2.contact_name) LIKE 'b%'
FETCH c2.contact_name cn
MINUS
FIND customers c3
FILTER lower(c3.contact_name) LIKE 'ab%'
FETCH c3.contact_name cn
```

## Charts

Append `VISUALIZE` after `FETCH` to draw the result. It maps **`FETCH` headers**, never
`entity.column` — so give every visualized column a header first. Add a chart only when it helps;
the rows come back either way. The chart guide has the full clause.

### Customers per country, as bars

```kql
FIND customers c
FETCH c.country country, count(c) amount DESC
VISUALIZE country AS x, amount AS y
DRAW bar
```

### Revenue per category and month, as lines

```kql
FIND orders o, o order_details od, od products p, p categories cat
FETCH cat.category_name category, month(o.order_date) month,
      sum(od.unit_price * od.quantity) revenue
VISUALIZE month AS x, revenue AS y, category AS color
DRAW line
LABEL title => 'Revenue per category and month'
```

## Measures: agg()

A measure is a named aggregate of one entity (the list is in the description of the database). It is
read with `agg(alias.measure)` and counts the rows of its own entity once, however the query joins.
That is the reason to prefer it where `sum(...)` over several joined entities would count rows twice.

### Freight and units per country, from two entities in one query

Freight belongs to `orders`, units to `order_details`. Joined together, a plain `sum` of the freight
would be counted once per order line; `agg` counts each order once.

```kql
FIND customers c, c VIA same_customer orders o, o VIA same_order order_details od
FETCH c.country country, agg(o.total_freight) freight, agg(od.units) units DESC
```

### Average freight, rounded

A measure may sit inside an expression; the column is named after what you wrote.

```kql
FIND customers c, c VIA same_customer orders o
FETCH c.country country, round(agg(o.avg_freight), 2) average_freight
```

### Countries with many orders

A measure in `FILTER` restricts the groups, not the rows.

```kql
FIND customers c, c VIA same_customer orders o
FILTER agg(o.order_count) > 30
FETCH c.country country, agg(o.order_count) orders DESC
```

A measure is not a column and takes no arithmetic inside the call:

```kql-invalid
FIND orders o
FETCH o.ship_country country, agg(o.freight * 2) doubled
```

## Before you send a query

1. Did you write `SELECT`, `FROM`, `WHERE`, `JOIN`, `GROUP BY`, `HAVING` or `ORDER BY`? Remove them.
2. Is every entity after the first linked to one that came before it?
3. Is every alias unique across the whole query?
4. Text in `'single'` quotes, dates in `"double"` quotes?
5. Call `validateKQL`. It answers with `ok`, plus `errors` and `warnings` carrying a line, a column
   and often a `didYouMean` with the right identifier. Fix and call it again. A query is correct only
   when `ok` is `true` — never answer with an unvalidated query.

If a name is not in these examples, take it from the description of the database rather than
guessing, and write every entity and column name exactly as it is written there.
