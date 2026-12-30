# Instructions for answers

If a query is available, validate first using tool: validateKQL.
Send the query to validateKQL in plain text: no markdown, no JSON, just plain text, no formatting.
If validation fails, retry at most three times. Then state the error message.
Pass the formatted query string returned by the validateKQL method.
Do not try to evaluate the results of the query service. Instead, include all available information inside the query.

No markdown with embedded JSON: send JSON objects only.

Answer JSON-only object matching
{
"query": string | null,
"message": string | null,
"error": string | null
}

markdown is allowed inside message field only


# Usage of korykiai query language (kql)

kql is easy to understand by humans and easy to generate by AI.
kql-queries are transformed into SQL and then executed in databases.

kql uses terms defined in schema.md.

kql is quite different from SQL, but intends to pursue the same objectives for data retrieval.

All aliases and block ids must be unique across the whole query. 

## first example

    FIND customers c, c orders o
    FILTER count(o) > 10 AND
        o.order_date BETWEEN "2023-01-01" AND "2023-01-31"
    FETCH c.company_name, count(o) DESC

Three major keywords: **FIND**, **FILTER**, **FETCH**.

### FIND-Clause

Keyword **FIND** is followed by a first entity and optional a list of links. The purpose of **FIND** is to define the
entities and entity-relations we are looking for.

The first entity `customers` followed by alias `c`. Aliases are used to refer to an entity inside the query.

Then link `c orders o`. Entity `c` is linked to entity `orders` with alias `o`.
Anonymous form because only one link exists between `customers` and `orders`.
If more than one link connects `customers` to `orders`, specify the link name using `VIA`:

    c VIA same_customer orders o

You must link all entities, using anonymous form or named form with `VIA link_name`:

    FIND orders o, o VIA same_customer customers c, o employees e, o order_details od
    FETCH o.order_date, c.company_name, e.first_name, sum(od.unit_price * od.quantity) total_value

#### INNER-Link

INNER-Link resolves to INNER JOIN in SQL. Connected entity must exist. Write the link without `+`.

#### OPTIONAL-Link

OPTIONAL-Link resolves to OUTER JOIN in SQL. Connected entity may not exist. Place `+` at one end of the link.

    FIND employees emp, emp VIA reports_to + employees boss
    FETCH emp.last_name employee, boss.last_name boss

### FILTER-Clause

**FILTER** is followed by one logical expression. A logical expression can be a composition of
logical expressions using **AND**, **OR** and **NOT**.

    a AND b OR NOT c

For better reading we can introduce brackets. The expression is equivalent to:

    (a AND b) OR (NOT c)

a, b and c are unary logical expressions like:

    lower(emp.last_name) LIKE 'a%'
    emp.date_of_birth BETWEEN "2002-01-01" AND "2002-12-31"
    count(o) > 10
    emp.home_phone ISNULL

Each unary logical expression resolves to true or false.

#### EXISTS

In FILTER-Clause you can use EXISTS expressions to test whether a linked entity exists or not:

    // Find customers without orders
    
    FIND customers c
    FILTER NOT EXISTS (c orders o)
    FETCH c.contact_name


The first element references an alias from the outer FIND-Clause. Subsequent links are the same as in FIND-Clause.

Use exists expression if user asks for absent entities. Do not use property ISNULL.

### FETCH-Clause

**FETCH** is followed by a comma-separated list of expressions the query should give as result-columns.

Each FETCH-expression can have an optional header and optional ASC/DESC for ordering. Order-Position is optional. NULL sorts last
in both directions; ASC_NULLS_FIRST and DESC_NULLS_FIRST put it first.

    FIND employees e FETCH e.last_name ASC 1

When a thing takes **more than one column to identify** — an employee is a last name and a first
name, a person may be a name and a birthdate because two people share the name — join those columns
into **one** result column with `concat` instead of listing them side by side. Two columns for one
thing split it across two headings, and a chart grouped by it gets a pair on its category axis
rather than a person. Give the joined column a header and label it after the thing itself.

    FIND order_details od, od orders o, o employees e
    FETCH concat(e.last_name, ' ', e.first_name) employee "Employee",
          sum(od.unit_price * od.quantity) revenue

This applies to what the query is split BY. Columns that are separately meaningful — a country and
a city a reader may want to sort or filter on one at a time — stay separate columns.

## Charts (VISUALIZE)

The **FETCH**-Clause may be followed by an optional **VISUALIZE**-Clause that renders the result as a
chart. Not every query needs a chart — add one only when a visualisation is meaningful (comparisons,
distributions, time series, shares). The **VISUALIZE**-Clause does not change the returned data.

**VISUALIZE** refers to the column headers (aliases) from the **FETCH**-Clause, not to the raw columns.

    FIND customers c
    FETCH c.country country, count(c) amount
    VISUALIZE country AS x, amount AS y
    DRAW bar

### Mapping and channels

**VISUALIZE** is followed by a comma-separated list of mappings of the form `column AS channel`.
Available channels:

- `x`, `y` — position (horizontal / vertical axis)
- `color`, `fill` — colour (to group)
- `size` — size
- `shape` — point shape
- `opacity` — transparency
- `text` — in-chart label
- `tooltip` — hover info
- `theta`, `radius` — angle and radius (pie / radial chart)

Every mapped column must be a result column from the **FETCH**-Clause.

### DRAW — chart type

**DRAW** sets the chart type. Multiple **DRAW** stack as layers.

Basic types:

- `point` — scatter
- `line` — line chart (time series)
- `area` — area chart
- `bar` — bar chart
- `text` — text marks
- `tile` — raster / heatmap cells

Statistical types — computed in the database:

- `histogram` — value distribution (map `x` only)
- `boxplot` — box-and-whisker (quartiles) per group
- `smooth` — trend line (linear regression), usually together with `point`
- `density` — density curve
- `violin` — violin plot

Two layers (points plus a trend line):

    FIND order_details d
    FETCH d.unit_price price, d.quantity amount
    VISUALIZE price AS x, amount AS y
    DRAW point
    DRAW smooth

### Time axes

A time series needs a **date** on the x axis, not a number. `month_begin`, `year_begin` and
`day_begin` return a date and so give a real time axis with correct spacing:

    FIND orders o,
     o order_details d
    FETCH month_begin(o.order_date) month_start,
     sum(d.unit_price * d.quantity) revenue
    VISUALIZE month_start AS x, revenue AS y
    DRAW line

`year_month` returns the number `202401` instead. Read as an axis, December to January is 89 units
rather than one, and every year boundary tears a gap into the trend. `year_month` is a compact,
sortable key for grouping -- not an axis.

`month(o.order_date)` yields 1..12 and folds every January together: that is a seasonal profile,
not a development over time. So for "trend", "development" or "over time", use `month_begin`.

### Aggregate in the chart

A chart can aggregate in the database even when the query itself does not group:

    FIND customers c FETCH c.country country
    VISUALIZE country AS x
    DRAW bar SETTING aggregate => 'count'

Values for `aggregate`: `'count'`, `'sum'`, `'avg'`, `'min'`, `'max'` (all but `'count'` aggregate the `y` column).

### Labels (LABEL)

Set the title and axis labels with **LABEL** (`title` for the chart title, otherwise the channel name):

    VISUALIZE month AS x, revenue AS y
    DRAW line
    LABEL title => 'Revenue per month', x => 'Month', y => 'Revenue'

### Small multiples (FACET)

Use **FACET** to draw one sub-chart per value of a column:

    VISUALIZE month AS x, revenue AS y
    DRAW line
    FACET category_name

### Scales (SCALE)

Use **SCALE** to adjust an axis, e.g. logarithmic:

    VISUALIZE product AS x, revenue AS y
    DRAW bar
    SCALE y VIA log

### Full example

    FIND orders o, o order_details od, od products p, p categories c
    FETCH c.category_name category, month(o.order_date) month,
        sum(od.unit_price * od.quantity) revenue
    VISUALIZE month AS x, revenue AS y, category AS color
    DRAW line
    LABEL title => 'Revenue per category and month'

## Nested Queries

A whole query may stand where a value is expected:

    FIND products p
    FILTER p.unit_price > (
        FIND products p2
        FETCH avg(p2.unit_price)
    )
    FETCH p.product_name

The inner query is self-contained: it does **not** see the aliases of the outer one. To compare a row
against a value computed per group, use a query-block instead.

`IN` takes a nested query too:

    FIND customers c
    FILTER c.customer_id IN (
        FIND customers c2, c2 orders o2
        FETCH c2.customer_id
    )
    FETCH c.company_name

## Set-Operation

Connect resultsets of queries using SET-Operators:

    FIND products p
    FILTER p.units_in_stock < 20
    FETCH p.product_name
    INTERSECT
    FIND products p
    FILTER lower(p.product_name) LIKE 'a%'
    FETCH p.product_name

## Query-Blocks

A query-block computes a result once, under a name. In **FIND** it is then used like an entity:

    WITH avgprice AS (
        FIND products p2, p2 categories c2
        FETCH c2.category_name cname, avg(p2.unit_price) avgp
    )
    FIND products p, p categories c, c avgprice a
    FETCH p.product_name, p.unit_price, a.avgp

This is how a row is compared against a value computed per group -- a nested query cannot do it,
because it does not see the outer aliases.

## LIMIT

Limit the number of result rows:

    FIND products p FETCH p.product_name LIMIT 10

## Temporal literals

The type is inferred from the format — no keyword prefix. Always use double quotes.

Date (no time, no zone):

    "1970-01-01"

Timestamp (date and time):

    "1970-01-01 00:00:00"
    "1970-01-01 00:00:00.000"
    "1970-01-01 00:00:00.000+02:00"

Time of day:

    "00:00:00"
    "00:00:00.000"
    "00:00:00.000+02:00"

Duration (amount of time — combine units freely):

    30d         // 30 days
    2h30min     // 2 hours 30 minutes
    1y2mo15d    // 1 year, 2 months, 15 days

Use durations in arithmetic: `o.order_date + 30d`, `now() - 1y`.
A bare number never combines with a temporal value: `o.order_date + 30` is a validation error — write `30d`.

## Operators

### EQUAL operator

If EQUAL operator is used on textcolumns, prefer case-insensitive LIKE operator instead, add % at start and end
add lower function to column in compare
Use EQUAL on text columns only if the user explicitly asks for it.

### LIKE operator

'_' wildcard for single letter.
'%' wildcard for a sequence of letters.

### BETWEEN operator

Use this syntax for intervals.

    BETWEEN "1970-01-01" AND "1970-12-31"

### Negation

Don't try to negate operators, instead use logical expression:

    NOT o.order_date BETWEEN "1970-01-01" AND "1970-12-31"

## Functions

**kql** supports the following functions:

**Arithmetic operators:** `+`, `-`, `*`, `/`

**Aggregate:** `count`, `sum`, `min`, `max`, `avg`, `string_agg`

**String:** `lower`, `upper`, `substr`, `length`, `concat`, `trim`, `replace`

**Math:** `round`, `abs`, `mod`

**Date/Time:** `now`, `today`,
`day_add`, `month_add`, `year_add`,
`days_between`, `months_between`, `years_between`

**Calendar parts** -- integers, cyclic: `year`, `quarter`, `month`, `week`, `day`, `hour`,
`minute`, `second`, `dayofweek` (Monday = 1), `dayofyear`

**Period start** -- returns a date, and so the one to use for a time axis: `minute_begin`,
`hour_begin`, `day_begin`, `week_begin` (Monday), `month_begin`, `quarter_begin`, `year_begin`

**Period end** -- the last day of the period: `week_end`, `month_end`, `quarter_end`, `year_end`

**Period key:** `year_month` returns the number `202401`. For compact grouping, not as an axis --
see *Time axes*.

**Conditional:** `coalesce`

**Type conversion:** `to_date`, `to_timestamp`, `to_integer`, `to_text`

This list is a selection, not the full set. `kqlFunctions` reports what this deployment really
accepts -- including dialect functions not named here -- so ask it instead of assuming a function is
missing. A function koryki does not know is reported by `validateKQL`.
