# Changelog

All notable changes to this project are documented here.

## [Unreleased]

### Added

- **A table says which thing a row is about**: `Table.businessKey`, the columns people know it by. Where a thing has
  several versions, the columns that order them are `ordered`, and `nulls` says whether a missing value is the oldest
  version or the newest. The whole key counts as a unique key. `Tables.thingKey` and `Tables.versionOrder` read it.
- `Table.nameColumns`, the columns that name the thing a row is about, in the order they are read. A name is no key.
  `Tables.nameColumns` reads it.
- `ASC_NULLS_FIRST` and `DESC_NULLS_FIRST` in KQL and IQL, wherever `ASC` and `DESC` stand. SQL's `NULLS FIRST` and
  `NULLS LAST` get a message that names the word to write.
- `SqlDialect.sortsNullsFirst`, `orderNulls` and `sortsDistinctOutside`, for a dialect of your own: the default is a
  database that takes NULL as the highest value and knows `NULLS LAST`.
- What is said about a query is there in French, Spanish, Italian and Portuguese (Brazilian wording), beside English and
  German.
- `WordedLocaleFormat` has the words of a duration in German, French, Spanish, Italian and Portuguese. It had English
  ones only.
- The errors that were in English only are messages now, in each language: the ones of the databases (`date_trunc`,
  lists, selectors, intervals), of `list_sort`, `to_interval` and format masks, and the hint of a function a database
  does not have.

### Changed

- **Breaking: the hint of an unsupported function is a `Message`**: `FunctionDefinition.unsupportedHint`,
  `getUnsupportedHint`, `FunctionRegistry.unsupportedVariadic` and `AggregateFunctions.COUNT_DISTINCT_HINT`.
- An unknown unit of `date_trunc`, and a duration that does not fit its column or a time of day, is a
  `KorykiaiException`. It was an `UnsupportedOperationException` or an `IllegalArgumentException`.
- **Breaking: NULL sorts last, for `ASC` and for `DESC`, on every database**, in the sort of a query, in `OVER (ORDER ...)`
  and in `string_agg` with a sort. The database decided it before: PostgreSQL, Oracle and Snowflake put NULL first for
  `DESC`, SQL Server, MariaDB and SQLite for `ASC`, so a `LIMIT` could return other rows. The SQL says it only where the
  database would do otherwise and the sort key can be NULL (see `nullable` in `db.json`).

### Fixed

- `WordedLocaleFormat` falls back to English for a language without words of its own, whatever the language of the JVM.
- A number that is too large, in `LIMIT`, a sort position, the frame of a window or a duration, and a date that does not
  exist, such as `"2026-02-30"`, get a message with their position. They ended in an exception of Java.
- The error of a query that was rewritten keeps its languages. It was in English.

### Removed

- **Breaking: `Column.namePos` is gone.** `Table.nameColumns` says the name. A `db.json` that still has `namePos` loads
  without a message and without a name: turn it into `nameColumns` first.

## [0.6.0] - 2026-12-29

0.5.2 was not published to Maven Central: coming from 0.5.1, read its section too.

### Added

- **A table states its keys**: `Table.primaryKey`, a list of columns, and `Table.uniqueKeys`, a list of such lists. A
  unique key needs no index any more, so a view or a table of a warehouse can have one. The catalog is refused if a key
  names an unknown column or one twice, or if a primary key has a nullable column.
- `Tables.primaryKey` and `Tables.uniqueKeys` read the keys. `isKey`, `identifying` and `hasKeyInformation` use them.

### Changed

- `count(x)` and `count_distinct(x)` over a table without a primary key use its smallest unique key over columns that
  are declared not null.
- Over a table without such a key they are refused with a message that says why: no key is stated, a column of the unique
  key may be null, or the catalog does not say whether it may. It was "identity is not allowed here", or "unknown column
  'null'" through a block.
- **Breaking: `Duration.Unit.QUARTAL` is now `QUARTER`.** The unit in a query is still `q`.
- `to_interval` with the unit `quarter`, added to a time of day, is refused with the message the other calendar units
  get. It was "Unknown interval unit"; the misspelt `quartal` gets that message now.
- `KQLReader` and `IQLReader` share their flow in `AbstractReader`; a reader names its lexer, parser and start rule.
- `koryki-northwind` is 0.6.0, whose catalogs state their keys as `primaryKey`.

### Fixed

- `SchemaExport` of `koryki-snowflake` wrote every column as `"nullable" : false`.

### Removed

- **Breaking: `Column.pkPos` is gone.** `Table.primaryKey` says the key. A `db.json` that still has only `pkPos` loads
  without a message and without a key: turn it into `primaryKey` first. The Northwind catalog is one that did.
- **Breaking: `Index.unique` is gone.** An index is an access path and no key; `Table.uniqueKeys` says what is unique. A
  `"unique" : true` in a `db.json` is ignored without a message: move its columns to `uniqueKeys` first.
- **Breaking: the deprecated forms that take a renderer instance are gone** from `Generator`, `Engine` and
  `EngineBuilder`. Pass a supplier: `() -> new SqlQueryRenderer(dialect, zone)`.
- **Breaking: the sample services have two constructors each**, `(database, renderers, info)` and `(database, renderers,
  locale, info)`. `build(...)` did the same as the first: write `new NorthwindService<>(...)`. For a resolver of one's
  own use `EngineBuilder`. What the five have in common is now in `SampleService`.
- **Breaking: public code that nothing used is gone.**
  - Classes: `PositionedTreeWalker`, `JdbcQueryRenderer`, `JdbcSelectRenderer`, and `RowAssert` and `StableFormatInfo`
    of the testkit.
  - `SqlDialect`: `renderFunction`, `renderType`, and `renderEncodedArithmetic` with an `Expression` on the left. A
    dialect overrides the form that takes the left side as SQL.
  - `CatalogLoader`: `blacklist`, `readInfos`, the `readHashSet` methods, `SCHEMA_RESOURCE` and `BLACKLIST_RESOURCE`.
  - `ValidateException.isOnlyUnsupported` and `isOnlyUnknownColumn`: `isOnlyDialectLimitation` covers both.
  - `Interval.start`, `stop`, `isStart` and `isStop`, `Range.overlaps`, 14 constants of `TypeNames`, and single methods
    without a caller.
  - `TestUtil` of the testkit: `unsupportedOnThisDialect` and `columnMissingOnThisDialect`, which
    `cannotRunOnThisDialect` covers, and the short forms of `expected` and `test`.
- The dialect modules except PostgreSQL and Snowflake, and `koryki-northwind`, no longer depend on Jackson themselves.

## [0.5.2] - 2026-12-26, not on Maven Central

### Added

- **Northwind's worked examples ship with its prompts**, as `ai/koryki/prompts/northwind/en/examples.md` in
  `koryki-northwind`, beside `prompt.md` and `schema.md`. A test validates every query in them. English only.
- Short Northwind texts for a chat that works in steps (`steps/overview.md`, `steps/instructions.md` and
  `steps/samples.md`), small enough for the first prompt of a local model.
- **`ColumnInfo` can say what an analysis concluded about a column**: `getAlias`, `getMetric`, `getQuantity`, `getGrain`,
  `isCyclic`, `getOrder` and `isSplit`, each with a default for a column nobody analyzed. New beside it are `Metric`,
  `TimeGrain` and `ColumnOrder`. Core itself concludes none of it.
- **Units and quantities are part of core**, in `ai.koryki.quantity`: `Quantity`, `Unit`, `QuantityKind`, `DimVector` and
  the `UnitRegistry` with the codes a catalog can use. They were in `koryki-derivation`. Units that do not go together
  stay mixed: euros and dollars and more euros are no euros. `comparableWith` replaces `compatibleWith` and asks for the
  same unit, not only for the same dimension.
- `UnitAudit.audit(schema)` lists the units and quantities of a schema that nobody knows.

### Changed

- **Breaking: a result is described as a whole, not as a list of columns.** `ResultInfo` has the columns and the
  `RowGrain`, which says what one row stands for; both are new in `ai.koryki.jdbc`.
  - The type parameter of `Generator`, `Engine`, `EngineBuilder`, `ResultConsumer`, `ResultProcessor`, `ListResult`,
    `CSVFileResult`, `XMLFileResult`, the Northwind services and the testkit is `D extends ResultInfo` in place of
    a `ColumnInfo`. With `EngineBuilder.headers` it is `Headers` in place of `HeaderInfo`.
  - `Function<KQLTranspiler, List<I>>` is `Function<KQLTranspiler, D>`, and `Generator.analyze` returns `D`.
  - `setInfos` and `getInfos` are `setInfo(D)` and `getInfo()`. `getColumns()` has the columns, and is empty and not
    `null` if nobody described the result. `formatRow` and `formatHeader` take these columns.
  - The constructors and methods that took a `Supplier` of columns are gone, `Generator.getInfo(Supplier)` too: pass
    `Headers::of` for `HeaderInfo::new`. `KQLTranspiler.infos(Supplier)` stays.
  - A `Generator`, an `Engine` and an `EngineBuilder` need such a function; `null` is refused.
  - `Engine.runSql` returns a `ListResult<ResultInfo>` described by `ResultInfo.NONE`.

### Fixed

- **An alias bound only inside `EXISTS` and used in `FETCH` is a violation, not a crash.** The validation ended in
  a NullPointerException, also for any other alias `FETCH` could not resolve. The message says that the alias is
  not visible outside `EXISTS` and is to be linked in `FIND`, or names the alias that was probably meant.
- **A `FIND` used as a value needs one column.** `FILTER i.date_sk IN (FIND last l)`, without FETCH, was written
  as `IN (SELECT 1 ...)`: it compared with the number 1 and returned nothing or wrong rows, **without an error**.
  It is refused now, and the message says what to add. More than one column is refused too; so far only the
  database did.
- **A query needs a `FETCH`.** Without one, the last `FIND` was written as `SELECT 1` and answered with a 1 for each row,
  **without an error**. It is refused now, and the message says what to add. A query block and an `EXISTS` still need none.
- **A name stands once in a `FETCH`.** `FETCH i.category a, i.brand a` was accepted: the result had two columns
  and one heading, and from a query block `x.a` returned the category under the heading of the brand, **without
  an error** on DuckDB. It is refused now, in a block also when one of the two names is the column's own
  (`FETCH i.brand, i.category brand`). The same names in every branch of a `UNION` stay valid, and so do two
  columns without a header in the final `FETCH`.
- **An `EXISTS` starts from the source it names.** It was always joined to the first source of FIND. `FIND
  store_sales s, s date_dim d FILTER EXISTS (d VIA same_first_sales_date customer x)` therefore compared the
  customer of the sale, **without an error**, because that link exists from `s` too; where it does not, the
  query was refused. Also from inside another `EXISTS`, whose filter was not looked at before: an `EXISTS` in
  there with a condition ended in a NullPointerException, and an unknown column was left to the database.
- **Counting the rows of a block reads the key, whatever the block calls its columns.** `count(x)` adds the key of the
  block's first source to the block. Where the block returned another column under that name, there were two of one
  name: `WITH b AS (FIND orders o, o customers c FETCH c.company_name order_id) FIND b x FETCH count_distinct(x)`
  counted 89 names instead of 830 orders, **without an error** on DuckDB. The added column gets a name of its own now.
- **An `EXISTS` inside a function starts from the sources of its query.** `FIND customers c FETCH sum(case(EXISTS
  (c orders o), 1, 0))` was refused with "unknown alias 'c'", although `FIND` names it. The same for an `EXISTS` in a
  function of `FILTER`. SQL Server does not allow a subquery inside an aggregate: there, fetch the `EXISTS` in a query
  block and add it up in the next one.
- A figure grouped by an `EXISTS`, `FETCH case(EXISTS (c orders o), 'yes', 'no') kind, count(c)`, is refused, and the
  message says how to write it. Most databases do not run it, and MariaDB answers with a wrong number.
- An `EXISTS` from an unknown alias says so, and one that gives its own source the alias it starts from
  (`EXISTS (o order_details o)`) is refused: the condition held for every row.

- **A link nobody wrote no longer regroups a query block.** `WITH b AS (FIND inventory i FETCH max(i.date_sk) d)
  FIND inventory i, i date_dim d, b x` looked up the link from `d` to the block, which added `date_sk` to the
  block and grouped by it: one row for each day in place of the last day, **without an error**, and another
  result with the sources in another order. A block with an aggregate, `DISTINCT` or a set operation that would
  have to return such a column is refused now if the link gives neither the alias it starts from nor `VIA`. The
  message offers both meanings, `d CROSS b x` and `d VIA same_date b x`. `c sales s`, where the link is written,
  still adds the column.
- **A link from an unknown alias, and two sources no link joins, are reported in words and at their place.**
  `FIND item i, sales VIA same_item store s` ended in a NullPointerException, `FIND a x, b y` in the bare names
  of the two sources (`o orders b y 11:22-11:36`), both at line 1.
- **Written-out columns of a join to a query block name what the block returns.** `x b y [country]` looked
  `country` up on the entity block `b` leads with, not on the block. A column of another source of the block,
  or a renamed one, was "unknown column 'country' on orders". A column both had was accepted, but the block
  returned it a second time and **grouped by it, so its figures were split without an error**. A name the
  block does not return is still looked up on that entity, so existing joins keep their meaning, except where
  the block returns another column under that name: now that one is compared.
- **A block that leads with another block can be joined**, with written-out columns, with `VIA` or with
  neither; it failed with "unknown start entity". Blocks made for measures lead with blocks, so two blocks
  with `agg()` could not be joined. A link needs a column of the entity behind the blocks: if the block does
  not return it, the error says which column to add to its FETCH.
- A join column that `VIA` adds to a block gets a free name (`customer_id_2`) when the block already returns
  one of that name. Two columns of one name are ambiguous to most databases.
- **A header a block gives a column is its name in the SQL too.** `WITH t AS (... FETCH i.category category)`
  defined `category`, but `t.category` was written as `i_category`, the name the database has for the column of
  the entity the block leads with, and the database refused the query. Only models whose names differ from
  those of the database are affected. A column without a header, of a linked entity or through several blocks,
  is now called the same in both places as well.
- **A column of a query block is known by its header only.** The name behind a header was valid as well:
  `WITH a AS (FIND orders o FETCH o.customer_id cust) FIND a x FETCH x.customer_id` passed the validation and
  failed in the database. It is an unknown header now, and the message names the right one, `cust`. A column
  without a header keeps its own name.
- An unknown join column of a block is a violation where it is written, also in `EXISTS (a [column] b y)`. It
  pointed at the FROM of the block, and in EXISTS it was found only when the SQL was made.
- **`count(x)` of a query block counts the rows the block returns.** It counted the key of the entity the block
  leads with, and added that key to the block when the block did not return it. A block that groups was refused
  by the database, a set operation by the validator, and **a `DISTINCT` block returned more rows, so the count
  was wrong without an error** (830 instead of 89 customers with orders). Such a block now returns a constant
  that is counted; `count_distinct(x)` takes the columns it groups by. Blocks that hand on the rows of their
  sources are counted by the key as before, now also when it is renamed in two blocks one after the other.
- `count(o)` next to the renamed key of the same entity (`FETCH o.order_id k, count(o)`) looked for a column `k`
  of the table and failed with "unknown column".
- **`MINUS` works on SQL Server, MariaDB, Trino and SQLite.** It was passed on as it is, and they call it
  `EXCEPT`. That is the default for every dialect now; Oracle keeps `MINUS`.
- **GROUP BY holds only what reads the rows.** A constant (`0`, `'all'`, `2 * 3`) or an uncorrelated scalar
  subquery next to an aggregate in FETCH used to become a grouping key. An integer literal in GROUP BY is a
  column position to DuckDB and PostgreSQL: `0` failed with "GROUP BY term out of range", `2` silently
  grouped by the second column. And any GROUP BY made an aggregate over no rows return no row instead of one.
  Such expressions now stay out of GROUP BY; when nothing else is grouped there is none, so the result is
  one row. A field of the select's own sources, a query block's column or an expression that reads one
  still groups.

### Security

- **The KQL and IQL readers refuse a query nested more than 200 levels deep, longer than 20,000 tokens or
  longer than 100,000 characters.** About 5,000 nested parentheses (10 KB of input) overflowed the parser's
  stack, and a chain of 10,000 `OR`s the SQL renderer's; an unbounded input was read and lexed in full. The
  deepest fixture query is 25 levels, the longest 727 tokens and 2,459 characters. Without `abort` a limit is
  a panic like any syntax error, with line and column; with `abort` it is a `LimitExceededException`. An
  input is read no further than the character limit, and the lexer stops at the token limit.
  The system properties `ai.koryki.antlr.parserlimits.maxdepth`, `ai.koryki.antlr.parserlimits.maxtoken` and
  `ai.koryki.antlr.parserlimits.maxchar` change the defaults; a value that is no positive integer is an error when the limits are first
  loaded, not a fallback. `setLimits(new ParserLimits(maxDepth, maxTokens, maxChars))` changes them for one reader.
- **A reader built from a `Reader`, `InputStream` or `File` reads it on the first lex instead of in the
  constructor**, so that limits set afterwards apply. An I/O error then surfaces as a `KorykiaiException`
  from `getQuery()`, and `getLinesOfCode()` counts only after lexing.

## [0.5.1] - 2026-12-05

### Changed

- **The difference of two points in time is the exact elapsed time, in every model zone.** `max(c.created_at)
  - min(c.created_at)` of `INSTANT` or `EPOCH` columns was measured on the model-zone wall-clock, so in a
  zone with daylight saving time it was an hour off across a change, and the two instants of the repeated
  fall-back hour were `0` apart. A difference with a wall-clock on either side (a naive `TIMESTAMP`, a
  `TIMESTAMP_WALLCLOCK` column, a calendar result) is unchanged: a wall-clock difference in the model zone.
- **The doubled hour of a wall-clock in a named zone is read as its first occurrence on every dialect.**
  `ts_new_york = 2024-11-03 01:30` is `05:30Z`. The engines' own conversions disagree (DuckDB, PostgreSQL and
  Oracle take the later occurrence, MariaDB, Trino and Snowflake the earlier), so the conversion is made natively, made
  again one repeat earlier (an hour, or 30 minutes on Lord Howe Island, from the zone's rules), and the earlier instant is kept when it comes back to the same wall-clock. This
  applies to `TIMESTAMP_WALLCLOCK` columns and to `to_utc`, and only for a zone that goes back; a column declared in the model zone itself is not converted at all. The SQL for such a
  column is a `CASE` that repeats the conversion, several times as long as before. The nonexistent
  spring-forward hour (`02:30` on the night New York goes forward) is shifted forward by the length of the skip on
  every dialect, as `java.time` does (`07:30Z`). DuckDB, PostgreSQL, SQL Server, Snowflake and Trino did that
already; MariaDB moved it to the instant of the change and Oracle refused it with ORA-01878, and now compute it (Oracle through
  `VALIDATE_CONVERSION`, so it needs 12.2 or later)
  (`SqlDialect.wallClockToUtc`).
- For dialect authors: `SqlDialect.wallClockToModelZone` is no longer overridden by the dialects; the default
  converts through the new `shiftWallClock`, which uses `zoneShiftTimestamp`, `zoneNameSql` and
  `timestampPlusHours` and `timestampPlusPartialHour` (all with defaults). `wallClockToInstant` is a new hook for an engine that reads a
  wall-clock next to an instant in its own zone (SQL Server).

### Fixed

- SQL Server: `America/Winnipeg`, `America/Edmonton` and `America/Vancouver` are no longer mapped to a Windows
  zone. From 2026-11-01 Manitoba, Alberta and British Columbia keep one offset all year (tzdata 2026e), so they
  no longer have the rules of `Central`, `Mountain` and `Pacific Standard Time`, which the table gave them;
  `WindowsZoneMapTest` failed on a JDK with that tzdata. The zones are refused with "no Windows time-zone name
  mapped" until the names Windows gave them are confirmed against a server that has them.
- A `DATE` given to `to_utc` or `at_zone` is its midnight on every dialect. PostgreSQL read it as a `timestamptz` in
  the session zone first, so `to_utc` went the direction of `at_zone` and the other way round
  (`SqlDialect.dateToTimestamp`).
- A point in time nested in an expression is read in the model zone: `hour(coalesce(c.ts, c.ts))`,
  `hour(max(c.ts))`. The conversion was made only for a bare column, so on SQL Server such a call read the
  offset the value was stored with, and the same call on an `EPOCH` column failed with `No function matches
  hour(BIGINT)`.
- SQL Server: an `INSTANT` compared with a wall-clock that is not a literal (`c.created_at >= c.planned`)
  was off by the model zone's offset, because `datetimeoffset` meets `datetime2` as if the latter were
  `+00:00`. The wall-clock is given the model zone's offset first, from either side.
- `JdbcDatabase.isZoneAware` did not recognise Oracle's `TIMESTAMP WITH LOCAL TIME ZONE` (JDBC type -102,
  none of the names it looked for). The type names the drivers report are now a test.
- An `EPOCH` column compared with a wall-clock that is not a literal (`c.epoch <= c.planned`) is read in
  the model zone first. DuckDB, PostgreSQL and SQL Server failed with a type error, and MariaDB compared
  the digits of the two and returned the wrong rows without a message.
- A failure to type a materialized instant argument is reported and not turned into the unconverted column.
- The SQL Server table of Windows zone names has 84 entries (it had 14), and a test checks that the zones
  sharing a Windows name have the same offsets over two years.
- `at_zone(x, zone)` of an `INSTANT` column applied the model zone twice and was wrong by its offset; of
  an expression (`at_zone(c.ts + 10h, 'UTC')`) it rendered `c.ts + INTERVAL '10 hour' AT TIME ZONE …` on
  DuckDB and PostgreSQL, which binds the zone to the interval and fails. The value is parenthesized
  (`SqlDialect.atomic`), and an instant is read in the model zone first.
- The date parts of an `EPOCH` column (`hour(c.epoch)`, `to_date(c.epoch)`) failed with `No function
  matches hour(BIGINT)`; they are those of the model zone, as they are for an `INSTANT`.
- On MariaDB and Trino the model-zone reading of an `EPOCH` column counted the zone twice for any zone
  but UTC: `FROM_UNIXTIME` and `from_unixtime` give the instant in the *session* zone, not in UTC.
- `Join.setOptional` no longer turns a FULL or CROSS join into INNER or LEFT.
- Explicit join columns in `EXISTS` are the correlation: `EXISTS (e [city] employees c ...)` rendered
  the relationship between the two tables instead (`e.reports_to = c.employee_id`), because the exists
  path dropped the columns before rendering. It showed only for two tables that have a relationship of
  their own and a different pair of columns written out; an explicit join that matched the relationship
  gave the same SQL either way.
- A branch of a set operation with a row limit (`FIND … LIMIT 5 UNION FIND …`) is limited by itself:
  it rendered as `SELECT … FETCH FIRST 5 ROWS ONLY UNION SELECT …`, a syntax error, and in the last
  branch the limit would have applied to the whole compound. The branch is now in parentheses, or a
  derived table where the database takes no parenthesized operand (SQLite, SQL Server):
  `SqlDialect.limitedSetOperand`.
- `count()` and other aggregates that read no column count as aggregates: `FETCH o.ship_country,
  count()` is grouped by `ship_country` (it rendered without a `GROUP BY`, which no database accepts),
  and a filter on `count()` moves to `HAVING`. `FunctionValidator.isAggregateOfColumnOrIdentity` is
  now `containsAggregate`.

### Added

- `ModelZoneContract` in `koryki-testkit`: the same twenty-five cases for a non-UTC model zone on every engine
  (`today()`, `now()`, the day and hour of an instant, in winter too, a literal, declared zones, DATE never
  converted, `at_zone` and `to_utc`, an epoch column, the repeated fall-back hour, differences of instants and
  epochs, a point in time inside an expression, comparisons with a wall-clock column and with a literal, an epoch
  against a wall-clock column, a missing value), run with `Pacific/Kiritimati` and `Pacific/Pago_Pago`, which
  are 25 hours apart and so need no pinned clock. A subclass per dialect says how to reach its database;
  `ModelZoneTest` in the DuckDB, PostgreSQL, MariaDB, Oracle, Trino, SQL Server and Snowflake modules.
  A case skips, with the reason, where the bed cannot hold its precondition: a MariaDB `TIMESTAMP` in
  place of a `DATETIME` for a wall-clock, or a Trino connector that exposes a naive `timestamp`.
  `ModelZoneSqlTest` (SQL Server, Snowflake) and `ModelZoneSqliteTest` need no server.
- docs/TEMPORAL.md: the chapter *Catalogs: declaring how time is stored* (where the declaration lives,
  what to declare for which column, what is refused, how a wrong declaration shows, and the mapping from
  OrionBelt and Apache Ossie), and the sections *The model zone*, *Storage declarations*, *DATE and TIME
  are never converted*, *The current time* and *Explicit crossings*. The elapsed-time contradiction in
  *Daylight saving time* is gone (`+ 1d` and `+ 24h` agree on every column), as is the claim that SQL
  Server needs CLR for `AT TIME ZONE`.
- A table has its own qualifier: `Table.qualifier`, the names in front of it, one exact name per part,
  over the schema's `schemaPrefix` (empty means none). Each part is quoted as one name. The logic is
  `ai.koryki.catalog.TableNames` and `LinkResolver.getQualifier`; the schema classes stay plain data.
  `SqlDialect.maxQualifierParts()` (Oracle, MariaDB and SQLite one, the others two) makes the renderer
  refuse a qualifier the engine would read differently.
- Which table is meant is a `TableIdentifier` (own qualifier and name), made by one method,
  `Tables.identifier(table)`; `Tables.startIdentifier(relation)`, `endIdentifier(relation)` and
  `identifier(entity)` do the same for what refers to a table. `Relation` has `startQualifier` and
  `endQualifier`, `Entity` has `tableQualifier`, all optional: a catalog without qualifiers is
  unchanged. Two tables of one name in different schemas are two tables; two of one identifier are
  refused when the catalog loads. The renderer writes the table's own name. `Schema.getTable(String)`
  is gone: `Tables.find(schema, identifier)` replaces it, and `Tables.find(schema, name)` is the table
  of that name without a qualifier. `LinkResolver.getDialectTable` is `getTableIdentifier`.

- Boolean literals `TRUE` and `FALSE` in KQL and IQL (`Expression.getBool`). They are typed BOOLEAN and
  written the way the other operand stores a boolean: 1/0 or 'Y'/'N' against an encoded column
  (`BooleanEncodings`), the keywords where the engine has them, 1/0 on SQL Server, SQLite and Oracle
  (`SqlDialect.booleanLiteral`, `booleanLiteralPredicate`). A literal on the left of a comparison with
  an encoded column is not adapted; write the column first.
- Default links: `Link.default` flags the link a query takes between two entities when it writes no
  `VIA`, so that adding a second link to a pair no longer breaks the queries that relied on the
  first. At most one per pair, never over a relation with a condition (checked when the resolver is
  built; `LinkDefaults`). A relation with a condition is never inferred from its tables alone. The
  ambiguity error names the candidate links.
- The relations of a schema are checked when the resolver is built, not only by the loader
  (`CatalogLoader.checkRelations`), so a schema made in code is checked too.
- `FULL` and `CROSS` joins. In KQL the marker stands where `+` stands: `e VIA reports_to FULL
  employees m`, `s CROSS categories c` (a CROSS join takes no `VIA` and no columns). `Join.kind`
  (`JoinKind`: INNER, LEFT, FULL, CROSS) replaces the boolean `optional`, which stays as an accessor
  (`isOptional()` is true for LEFT and FULL). IQL writes `JOIN FULL`, `JOIN CROSS`. FULL is refused
  where the database has no `FULL OUTER JOIN` (`SqlDialect.supportsFullJoin`, false for MariaDB).
- A relation can have a `condition`: a conjunction of comparisons between a column of its start
  table and a column of its end table, e.g. `start.sal BETWEEN end.losal AND end.hisal`, for a join
  that is not an equality of columns. See docs/CATALOG.md. A relation without columns and without a
  condition joins as a CROSS JOIN. Conditioned relations join entities, not blocks.
- `SetOperationValidator`: the branches of `UNION`, `UNIONALL`, `MINUS` and `INTERSECT` must return
  the same number of columns. The query is refused with the branch that does not fit, instead of
  the database's error about the generated SQL. The number is checked, not the types.
- `KQLTranspiler.iqlToContext()` and `IQLTranspiler.iqlToContext()`: where in the source each node of
  `getQuery()` was made from, read-only, for a consumer that analyses the query and points at the text
  it speaks of (`Range.of(iqlToContext, node)`).
- `Table.indexes` in the catalog (`Index`, `IndexKey`): the access paths of a table, optional and
  stating facts only (method, operator class, keys; a key may be one value inside a JSON column). A
  catalog without them is read, written and rendered as before.
- On PostgreSQL a comparison of one key of a map of text with a text (`t.attrs@color = 'red'`) is asked as
  containment (`attrs @> '{"color":"red"}'`) when the table has a GIN index over the column, and several
  such comparisons of one column are one containment. Not under a negation or in a value, not for a key
  with an index of its own, not without `indexes` in the catalog. `SqlDialect.servesJsonContainment`
  and `jsonContainment` are the dialect's part; the other dialects write the comparison as before.
- `PostgresqlIndexes` reads the indexes of a table from `pg_index` into catalog `Index` entries.

### Changed

- **Breaking: temporal values are handled as OrionBelt and Apache Ossie handle them** (docs/TEMPORAL.md,
  chapters *Time zones* and the new *Catalogs*). A `DATE` and a `TIME` are never converted between zones;
  an instant is read in the model zone, the zone of the query. Compatibility was not a goal.
    - `DATE_WALLCLOCK:<zone>` is removed. A date is a calendar day with no instant, so there is nothing
      to convert; a catalog that declares it fails to load with a message that says so
      (`WallClockEncoding.parse`). `TIMESTAMP_WALLCLOCK:<zone>` is unchanged. Declare the column as a
      plain `DATE`, or as a `TIMESTAMP` if it holds an instant. The `date_new_york` column of the
      temporal test bed is a plain `DATE` now, and `zoned_wallclock_date` is gone.
    - `now()`, `clock_now()` and `today()` answer in the model zone. They rendered the engine's own clock
      (`CURRENT_DATE`, `CURRENT_TIMESTAMP`, `GETDATE()`), which is the *server's* zone, so `today()` was
      the wrong day for every model zone but the server's. `now()` is the current instant as a `TIMESTAMP`
      wall-clock in the model zone, `today()` its date. The SQL changed on every dialect except SQLite
      (UTC only): `timezone('UTC', statement_timestamp())` on PostgreSQL, `CAST(CONVERT_TIMEZONE('UTC',
      CURRENT_TIMESTAMP) AS TIMESTAMP_NTZ)` on Snowflake, `SYSDATETIMEOFFSET()` moved into the zone on
      SQL Server, and so on. `SqlDialect.currentInstant`, `instantToWallClock` and `currentDate` are the
      hooks; `CurrentTimeFunctionDefinition` renders the three functions.
    - An `INSTANT` or `EPOCH` column stays a point in time for comparing, ordering and aggregating, and is
      read as a model-zone wall-clock where a calendar operation needs it: date parts, `x_begin`,
      `x_end`, `x_add`, `to_date`, duration arithmetic, `at_zone` and `to_utc`. What these return is a
      plain `TIMESTAMP`, no longer typed `INSTANT`: it used to arrive as an `OffsetDateTime` in the
      JVM's zone, which changed with the machine. `INSTANT + 24h` is wall-clock arithmetic like every
      other, and `−` between timestamps is a model-zone wall-clock difference (exact elapsed time in a
      model zone without DST, as before for UTC).
    - A zone-aware `TIMESTAMP` column is read as an `Instant` and shown as the model-zone wall-clock
      (`JdbcDatabase`, `CoreDecoder`).
    - `EPOCH:<unit>` is `SECONDS`, `MILLIS`, `MICROS` or `NANOS`. Any other unit was accepted and read as
      seconds, so `EPOCH:DAYS` shifted every value by a factor.
    - `EngineBuilder.build()` refuses a database and a renderer that were built for different model
      zones (`Database.getModelZone()`, `SqlRenderer.getModelZone()`): the answers were wrong by the
      difference and nothing said so. SQLite accepts UTC only, and says so when the renderer or the
      database is built. SQL Server maps `Pacific/Kiritimati` and `Pacific/Pago_Pago` to Windows zone
      names; a zone it cannot name is refused with the zone in the message.
- A syntax error says where it is (line and column, 1-based) and what was meant: a keyword in the wrong
  case or a mistyped one is named (`use FIND`, `did you mean FILTER?`), the alternatives are listed in
  the writer's words and not the grammar's (`expected AND, '+', @index` and not `SELECTOR_INT`), and a
  mistyped word is reported once. Lexer errors are collected as the parser's are and arrive as a
  `PanicException`; in abort mode the first one still throws. The rule stack is no longer in the message
  (`GrammarException.getRuleStack()`).

## [0.4.0] - 2026-10-17

### Added

- `unnest` makes a list into rows, written as a source after the one the list comes from: `FIND
  orders o, o unnest(o.items) i FETCH i.sku, sum(i.qty * i.price)`, and `o + unnest(o.items) i` to keep
  the parent whose list is empty or NULL. The columns of the alias are the fields of the element,
  `value` for an element that is no struct, and `ordinal`. The list is any expression of a list
  type: a column, a list in a struct, what a lambda made, or a field of the rows of an earlier unnest
  (`i unnest(i.opts) o`). The rows are typed from the list when the query is checked, so nothing is
  added to the catalog, and the model's words name the fields. Every dialect writes a lateral join:
  `UNNEST` on DuckDB, PostgreSQL and Trino, `LATERAL FLATTEN` on Snowflake, `APPLY TABLE()` on Oracle,
  and for an array that the catalog declares inside JSON, `json_each`, `JSON_TABLE` and `OPENJSON`
  on SQLite, MariaDB and SQL Server (`unnest(t.doc@a@b)`). The position is asked of the database only
  where the query reads it. What a dialect cannot do is refused with a message instead of failing in
  the database: Oracle has no position for the elements of a collection, and an outer unnest takes no
  condition on Trino, Snowflake, Oracle and SQL Server; Snowflake `FLATTEN` leaves a NULL element out.
  `count(i)` is refused (the rows have no key), and so is every other function as a source, `unnest`
  in an expression, in `EXISTS`, as the first source, with `VIA`, and of JSON that is not declared as
  an array. [Nested values](docs/NESTED.md#unnest-one-row-per-element) has the table.

- `FunctionCategory` has `LIST` and `LAMBDA`: the list functions and those that take a lambda have a
  generated page each, `docs/functions/list.md` and `docs/functions/lambda.md`, which replace the
  `other.md` they were first generated into. The function and dialect pages are generated again; they
  had not been since the list functions came in.

### Changed

- The grammar: a `source` is an entity or a function call, in KQL and in IQL, and an IQL `join` need
  not name a criterion where its source is a call (an IQL join to an entity still has to, and the
  validator says so). `ai.koryki.iql.query.Source` has `call`, and no name, for a list made into
  rows; the rest of what is known about its rows is kept by the analysis, in
  `IQLVisibilityContext.rowsOf`, not in the bean.

- For dialect authors: `SqlDialect.unnestJoin` writes the join of a list made into rows, from the
  keyword on, and takes the condition of an outer join (an engine whose outer join takes none
  refuses it); `unnestColumn` reads a column of the rows. Both are refused by default. `unnest`
  is a function of the new kind `FunctionKind.SOURCE`, argument family `Families.LISTABLE`, and a
  dialect that supports it registers `ListFunctions.supported("unnest")`. `Rules` takes the
  visibility context as a fifth constructor argument, and `SelectorNamesRule` and `SelectorLevels` the
  rows of the sources they translate for.

- For dialect authors: the record `NestedSupport` has two more components, `unnestPosition` and
  `unnestCondition` (the constructor takes seven, not five), and `withoutUnnestPosition()` and
  `withoutUnnestCondition()` declare what a dialect cannot do; `NestedSupportValidator` refuses it. A
  violation of a source that is a call has the category `source`.

### Fixed

- The fields of an `unnest` element were written unescaped into the JSON path literal on MariaDB and
  SQL Server, and a backslash in a field name was not escaped on SQLite. The catalog is untrusted
  input, so a field name with a quote could leave its literal. They now go through
  `NestedSql.jsonMemberPath` and `NestedSql.literal`, as a member selector does, and
  `HostileSelectorTest` holds the three dialects to it.

- `unnest` in a block (`WITH b AS (FIND t, t unnest(t.items) i ...)`) failed with `unknown link: null`;
  the check for a block that refers to itself assumed that every join has a criterion.

- `./gradlew verify` clears the database versions of an earlier run before it starts, so a server
  that is not reached cannot show the version of one that was in a record.

## [0.3.0] - 2026-10-15

### Added

- Nested values: postfix selectors and lambdas for lists, structs, maps and JSON. `t.tags@1`,
  `t.tags@-1`, `t.tags@2:`, `t.dims@w`, `t.attrs@'a key'`, `t.doc@a@b@1` select from a value of the
  type the column has (positions count from 1, from the end when negative, NULL where nothing is);
  `list_transform`, `list_filter` and `list_reduce` take a lambda, `list_transform(t.scores, (x, i)
  -> x * i)`. The grammar, the type model (ARRAY, STRUCT, MAP and JSON as a tree of types with
  `TypeSyntax`, `TypePath` and the recursive `Column`), typing, validation and rendering for every dialect
  are in, with a complex-types test bed per dialect (DuckDB, PostgreSQL, Trino, Snowflake, Oracle;
  SQL Server, MariaDB and SQLite for JSON). `docs/NESTED.md` says what is promised and what each
  dialect does. A lambda parameter is used by the name it is declared with, `x -> x * 2`, and a
  selection from it is `it@price`; where a function argument is a bare name it is the parameter of
  the lambda that declares it, and otherwise an alias as before. A parameter may not be named like an
  alias in sight, nor like the parameter of the lambda around it.

- A column says its type in a concept, and a concept says what a container is made of: a STRUCT
  has `entries` (its fields, in order), an ARRAY the entry `element` (and an `arraySize`), a MAP the
  entries `key` and `value`. An entry is the spelling of a type (`"VARCHAR"`), the name of a concept
  of the schema, or a concept of its own, written as an object, that belongs to this entry alone;
  every part can carry a label, a unit, a quantity, a presentation and an encoding. A container
  stored as JSON (JSON, JSONB, VARIANT, VARCHAR, TEXT) has the encoding `JSON`. `dialectType` of a
  container, if it is a spelling, is checked against its entries. A size parameter may be `MAX`
  (`NVARCHAR(MAX)`) or carry Oracle's unit (`VARCHAR2(10 CHAR)`).

- A model says in its own words what a concept says in the language of the schema: the members of
  an attribute and the notions of the model carry the label, comment and description of the parts
  of a nested column and of a shared concept, and `SchemaToModel` drafts them from the schema.
  Selectors write the names a model gives to the fields of a struct (`t.address@position@lat`),
  through blocks and inside EXISTS, and `KQLFormatter` translates them between models.
  `WordingAudit.audit(schema, model)` lists what a model has not said in its own words, as missing
  or still the words of the schema.
  `Translator.selectors`, `DictionaryTranslator` with a schema and `LinkResolver.dictionary(from, to,
  schema)` are the API of that translation. A column that refers to a shared concept is audited like
  any other, and its parts are the notion's to say unless the attribute has members of its own.

- `./gradlew verify` runs the tests of every module and writes `docs/verification/<version>.md`: the
  tests, skipped and failed of each module, the version each database says it is, the commit and the
  northwind pin. A dialect whose server was not reached is "not verified" there, however green the
  build is. `docs/VERIFICATION.md` explains it; `release.yml` refuses a tag without the record of its
  version, or with code changed since the commit the record names.

- A selector that does not fit says so in the names of the model: `t.address@hoehe` under the German
  model is "no field 'hoehe' in STRUCT(strasse:TEXT,position:STRUCT(breitengrad:FLOAT,...),...); its
  fields are strasse, position, phones", for a column of a table and for one that a block projects.
  `TypeDescriptor.portable(PartNames)` and `Selectors.apply(type, steps, PartNames)` take the names,
  `MemberNames.Level.partNames()` gives them; the plain keys are still what a caller without a model
  gets. A selection from the parameter of a lambda, or from a computed value, has no column to take
  names from and keeps the keys.

- `docs/MEMBERS_AND_NOTIONS.md`: where a model names the parts of a nested column, what a name does,
  what is checked and how to find what a translation has left out.

- The bed with a concept that columns share, `check_shared`, on every dialect, in the catalogs of the
  northwind repository: `home` and `work`, and the elements of `route`, are one concept `point`.
  `SharedConceptContract` in the `testkit` is the one set of checks every dialect runs against it
  (the same answers through the English model and through the German names of the notion), and a
  dialect test extends it.

- The nodes of a nested column carry labels, descriptions, units, quantities and presentations, and
  `ConceptNodes.node` finds the concept a selector chain ends at, so what a consumer explains a nested
  result column by is in the catalog (the complex catalogs have it on every part). The flatten views
  inherit the annotations of the element. A node whose children do not fit its family (an ARRAY with
  fields) is refused when the catalog is read.

- A JSON column that stores a map (PostgreSQL, Oracle) can say so: `value`, and `key` INTEGER when the
  keys are integers written as text, make `t.attrs@color` a text and `t.lookup@1` the member `"1"`,
  as on a dialect with maps. What the catalog declares about JSON also survives `coalesce` and `CASE`
  when every branch declares the same, and the same elements in a fixed size and in a list reconcile
  to a list. A lambda that is a predicate (`list_filter`, `list_any`, `list_all`) has to answer yes
  or no, and the message for a JSON value where a list or a number is wanted says what to do.
  `NestedSupport.comparable` declares the nested values an engine takes in a comparison, a grouping,
  an ordering or `min`/`max` (Oracle takes no collection), and a query that does it is a positioned
  violation instead of an ORA error.

- Typed JSON: a catalog declares the content of a JSON column as a container concept with the
  encoding `JSON` (`n` INTEGER and `a.b` an array of INTEGER), and a selection that reaches one is
  that scalar, so `FILTER t.doc@n > 0`, arithmetic, `sum` and `GROUP BY` work without a cast.
  `TypeDescriptor.shape()` carries the declared content of a JSON type; the complex catalogs
  declare `doc`.

- A JSON array declared as a list of scalars is a list: the list functions and lambdas apply to
  `t.doc@a@b` on DuckDB, PostgreSQL, Trino, Snowflake and (without lambdas) Oracle. New
  `SqlDialect.jsonList` and `declaredScalarType` hooks.

- `SqlDialect.nestedSupport()` declares what an engine can do with nested values (the kinds of value
  a selector may reach into, JSON positions from the end, a lambda over a list made from a JSON array).
  A use it cannot express is now a positioned `unsupported` violation of the query
  (`NestedSupportValidator`) instead of an exception while rendering, and the support table in
  `docs/NESTED.md` is generated from the declarations (`./gradlew :tools:nestedMatrix`).

- Flatten views: `FlattenViews` (module `tools`, task `flattenViews`) generates, for a list column,
  the view with one row per element (parent key, `ordinal`, struct fields or `value`) in the SQL of
  DuckDB, PostgreSQL, Trino, Snowflake and Oracle, plus the catalog and model entries and the relation
  to the parent. The complex test beds carry three of them; see `docs/NESTED.md`. For SQL Server,
  MariaDB and SQLite the generator flattens an array declared inside a JSON column (`doc:.a.b`).

- A JSON value can be cast to the scalar it holds: `to_boolean`, `to_float`, `to_double`,
  `to_integer`, `to_bigint`, `to_smallint`, `to_decimal`, `to_text` and `to_varchar` accept JSON, so
  `FILTER to_integer(t.doc@n) > 0` and `to_text(t.attrs@color) = 'red'` work on every dialect that
  has JSON. New `SqlDialect.jsonScalar` and `selectionScalar` hooks; a dialect with JSON implements
  them.

- What a list answers about itself: `list_size`, `list_contains`, `list_sum`, `list_min`, `list_max`
  and `list_avg`, on DuckDB, PostgreSQL, Trino, Snowflake and Oracle, and `x IN t.tags` for the
  membership of a value in a list column. `length(list)` is refused and names `list_size`.

- Shaping and making lists: `list_sort`, `list_distinct`, `list_concat`, `list_any`, `list_all`,
  `list(a, b, ...)` and the aggregate `list_agg`, on DuckDB, PostgreSQL, Trino, Snowflake and Oracle.

- The parts of a nested column have names in the language of a model: `Attribute.members` and
  `Member.members` say, by the physical key of the entry, what the language calls a field of a struct
  and how it is worded (`Member` has a `name`, a label, a comment, a description and members of its
  own), and `Model.notions` says the same once for a concept the columns refer to by name.
  `MemberNames` walks the concept and the names together and answers both ways, and the resolver of
  a model checks them against the schema: a member is an entry of its concept, no two fields have the
  same name, a notion is a notion of a concept the schema has.

### Changed

- **Breaking: a column has a concept, and nothing else that says its type or its wording.** The
  fields `label`, `comment`, `description`, `typeFamily`, `typeEncoding`, `dialectType`, `fields`,
  `element`, `key`, `value`, `length`, `unit`, `quantity` and `presentation` are gone from
  `ai.koryki.catalog.schema.Column`, which keeps `name`, `nullable`, `pkPos`, `namePos` and either
  `concept` (its own) or `conceptRef` (the name of a concept in `Schema.concepts`). A `db.json` with
  the old fields no longer loads; rewrite it with `MigrateCatalogs`, which is in the history of
  this repository before the fields were removed (find it with `git log -S MigrateCatalogs`; it ran
  as `./gradlew :tools:migrateCatalogs`). `TypeDescriptorParser.parse(Column)` is `parse(where, family, encoding, dialectType)` for a
  scalar; the containers are typed by `ConceptResolver`. This release reads the catalogs of
  `koryki-northwind` 0.2.2 and later (it is built and tested with 0.2.3) and needs a
  `koryki-derivation` that reads concepts; with the released derivation, or the catalogs of
  `koryki-northwind` 0.2.1 or older, it does not work.

- For dialect authors: a step of a selector keeps the name as it was written, `Selector.written()`,
  and says the entry of the schema it goes to, `Selector.key()`, which differs where a model gives a
  struct field another name. A dialect that reads the name of a step must read `key()`; the helpers
  of `NestedSql` do. `Selector` has no `key` property in JSON.

- The scripts that create the Northwind database for PostgreSQL, MariaDB, Oracle, SQL Server,
  Snowflake and SQLite, their `BuildNorthwind` loaders, `Script`, `ExportJson` and the committed
  `northwind.sqlite` moved to the northwind repository (modules `postgresql`, `mariadb`, `oracle`,
  `mssql`, `snowflake`, `sqlite`, `loader`), so a change of the Northwind schema is a release of that
  project only. The SQLite suites now take `northwind.sqlite` from `koryki-northwind-sqlite`; the
  `*NorthwindScript` Gradle tasks are gone.

### Fixed

- An aggregate over a selection, `sum(t.scores@2)`, was not taken for an aggregate: the other
  items of the query were not grouped. It is now, like an aggregate over a column.
- On Oracle an element of a VARRAY could be the element of the first row: `t.route@2@lat`, a scalar
  subquery over `TABLE(list)` in an inline view numbered by `ROWNUM`, is run once for the whole
  statement (measured on Oracle Database Free 23.26.2, reproduced without koryki in `docs/NESTED.md`),
  so every row got the answer of the first, an empty or NULL list included. A position now carries a
  test of the list for NULL, `... WHERE E1.RN = 2 AND t.route IS NOT NULL`, which makes it a
  correlated subquery again. The SQL of every position on an Oracle collection changes with it; a
  golden of your own has to be written again.

## [0.2.1] - 2026-09-30

### Added

- A signature for the SQL: `Engine.withSignature(String)` (and `EngineBuilder`, `Generator`) writes a
  comment right behind the first `SELECT`, so a statement handed to a database or to an external
  system, such as a hosted MCP server, can be traced back to whoever produced it. `SqlRenderer`
  gets `setSignature` as a default that does nothing, so a renderer a caller makes itself keeps
  working; `SqlQueryRenderer` writes it.

### Fixed

- A block could not correctly reference an earlier sibling block — only self-reference (a
  recursive CTE) rendered correctly. `BlockRecursionDetector` treated any reference to a name that
  is not a catalog entity as recursion, so a plain chain onto an earlier block wrongly emitted
  `WITH RECURSIVE`; `InferJoinColumnsToBlockRule` added an inferred join column to the block
  currently being rendered instead of the block actually referenced, so a chain through a `VIA`
  join failed to render at all (`missing joinColumn`) unless the referenced block happened to
  already select that column. Both now compare the referenced name against the block's own id
  instead of only asking whether it is a catalog entity. Verified end to end against DuckDB,
  SQLite, PostgreSQL, MariaDB, Oracle and Trino with three new fixtures (`block_chain`,
  `block_chain_join`, `block_chain_three_deep`).
- A `select` used as an expression — a scalar subquery in a FETCH item, in a FILTER comparison,
  anywhere an expression may stand — reformatted to KQL text that failed to reparse, and, when
  correlated to an outer alias, to text the formatter itself rejected with `missing source`.
  `KQLFormatter` always branched a nested select off its own root scope instead of the enclosing
  select's, dropping the parentheses the grammar requires and any outer alias to correlate
  against. It now goes through the same per-select scope (`subSelect`) `EXISTS` already used
  correctly. SQL rendering itself was never affected, only the formatter's KQL round-trip.
- `docs/functions/aggregate.md` described the aggregate functions as they were before `median`,
  `quantile_cont` and `quantile_disc`.

### Changed

- `koryki-northwind` 0.2.1, which carries the block-chain fixtures; `jackson-databind` 3.2.3.

## [0.2.0] - 2026-09-27

**A database does not have to be JDBC**

- `Database.executeInto(sql, processor)` is the entry point `Engine` now calls. A database that is
  reached through a service instead of a connection implements it and `close()` and nothing else;
  the two methods that take JDBC types (`PreparedStatement`) are defaults that refuse. `JdbcDatabase`
  and every existing implementation are unchanged: the default `executeInto` is the JDBC route it
  always took.
- `Engine.executeSQL` and `executeKQL` with a `Consumer<Statement>` hook still work on a JDBC
  database; on any other they throw `UnsupportedOperationException` rather than ignore the hook.
- `Database.allowsConcurrentExecution()`, `false` unless a database says otherwise. A `JdbcDatabase`
  wraps one connection and stays `false`; a stateless service can answer `true`, and a caller that
  would otherwise queue its calls — one lock in front of one connection — no longer has to.

**A renderer is for one caller at a time, and a generator can make one for each**

- `SqlQueryRenderer` keeps the query it is rendering in fields, so one instance shared by two
  threads renders one into the other — about a quarter of the results, in a test with eight threads,
  were another query's SQL. This was nowhere written down; `Generator` said the opposite ("immutable,
  and therefore shareable"). It is now stated on `SqlRenderer`, `SqlQueryRenderer`, `Generator`,
  `Engine`, `EngineBuilder` and `Database.allowsConcurrentExecution`, and in `docs/IQL.md` and
  `docs/JDBC.md`. The renderer class itself is unchanged.
- `Generator`, `Engine` and `EngineBuilder` (and `EngineBuilder.headers`) take a
  `Supplier<? extends SqlRenderer>` in place of the renderer:
  `EngineBuilder.headers(database, resolver, () -> new SqlQueryRenderer(dialect, zone))`. Every
  operation — `toSql`, `executeKQL`, `validateKQL`, `warningsKQL`, `analyze` — asks it for one
  renderer and uses that one throughout, so an engine built this way can be built once and shared
  between threads. `getRenderer()` returns a new renderer on each call, so what asks it for one —
  `withInfo`, the visualize engine — is covered too.
- The four ready-made services in `koryki-northwind` (`NorthwindService`, `TemporalService`,
  `TypecheckService`, `OraViewService`) take a renderer supplier the same way, in every constructor
  and `build` factory: `NorthwindService.build(database, () -> new SqlQueryRenderer(dialect, zone))`.
- **Deprecated:** the constructors and `EngineBuilder.headers` of `Generator`, `Engine` and
  `EngineBuilder` that take a renderer instance, and the matching constructors and `build`
  factories of the four services. They work as before, and an engine built from one renders every
  query on that one instance, so it is for one caller at a time. Nothing is removed: existing code
  compiles unchanged, with deprecation warnings.

**A schema in front of the tables**

- `Schema.schemaPrefix` (`db.json`: `"schemaPrefix": "sales"`), optional. The renderer writes it in
  front of every base table — `FROM sales.customers c` — including joins and `EXISTS`
  sub-selects, and never in front of a block. It goes through `renderIdentifier` like every other
  catalog name. Absent, and blank, mean none: existing catalogs render exactly as before.

**Catalogs are written without their nulls**

- `Util.write` no longer writes properties whose value is `null`. A `db.json` or `model.json` written
  this way is smaller and reads back to the same catalog, and a property that a catalog does
  not use, such as `schemaPrefix`, simply is not there.

**`percent_rank`**

- `percent_rank()` — where a row sits along its window, from 0 (first) to 1 (last):
  `(rank - 1) / (rows in the window - 1)`. Requires an `ORDER` inside its `OVER` clause, the same
  rule `rank` and `dense_rank` already carry. Chosen from a survey of real analyst queries against
  a third-party financial MCP server, and measured directly against DuckDB, PostgreSQL, MariaDB,
  Oracle, SQL Server, SQLite and Trino (2026-09-27): native and identical on every one of them,
  Snowflake included per its own published reference. No dialect override was needed. `median` and
  `percentile_cont` were the other candidates from that same survey — see the next entry for why
  they were measured out at the time, and implemented anyway.

**`median`, `quantile_cont` and `quantile_disc`**

- `median(value: numeric)` — the middle value of the sorted inputs, the average of the two middle
  values when there is an even number of them. `quantile_cont(fraction, value)` — the value at
  *fraction* of the way through the sorted inputs, interpolating between the two nearest when it
  falls between them; `quantile_cont(0.5, x)` is `median(x)`. `quantile_disc(fraction, value)` — the
  same reading, but never interpolates: the result is always one of the actual input values, so its
  return type tracks the value argument's own type (`ARG1`) rather than always coming back
  fractional (`FLOAT`, `median`'s and `quantile_cont`'s type) the way an interpolated result must.
- These are the two candidates the `percent_rank` entry above measured against the same seven
  engines and did not qualify by that survey's own majority bar: DuckDB, PostgreSQL, Oracle and
  Snowflake support them natively, as `MEDIAN`/`PERCENTILE_CONT`/`PERCENTILE_DISC ... WITHIN GROUP`;
  MariaDB and SQLite have no ordered-set aggregate syntax at all, Trino's parser rejects
  `WITHIN GROUP` outright, and SQL Server accepts `PERCENTILE_CONT`/`PERCENTILE_DISC` only as window
  functions, never as a plain `GROUP BY` aggregate — a four-to-four split, not a majority.
  Implemented anyway, on explicit request: native rendering for duckdb/oracle/snowflake, one
  override for PostgreSQL (no native `MEDIAN`; `PERCENTILE_CONT(0.5) WITHIN GROUP` is exactly the
  same computation, not an approximation — measured equal to Oracle's native `MEDIAN` on the same
  input), and a clean `unsupported()` refusal on the other four — caught before a query ever
  reaches them, with a message naming the function, rather than a driver error after the fact.
- DuckDB's own `quantile_cont`/`percentile_cont` carries a real numeric quirk here, unrelated to
  koryki: computed over a fixed-scale `DECIMAL(18,2)` column, it truncates the interpolated result
  to that same scale instead of widening to full precision, so an exact `25.875` comes back `25.87`
  where PostgreSQL and Oracle both answer the precise value. Not a rounding-convention difference —
  round-half-even would give `25.88`, not `25.87` — DuckDB's ordered-set aggregates compute in the
  input column's own decimal scale and lose the digit past it. Marked `// ignore=duckdb` on the two
  affected fixtures, the same convention already used for a Snowflake rounding boundary in `avg`'s
  moving-average fixture.

### Fixed

- `NorthwindDuckdb.northwind()` and `NorthwindDuckdb.fromResource(String)` no longer copy the
  Northwind database to one path shared by every process, `/tmp/korykiai.duckdb`. Programs that
  started together replaced that file under each other, and each one that found it locked by
  another died with `Could not set lock on file` -- six started at once left one alive. The copy
  now goes to `korykiai-<pid>.duckdb` in `java.io.tmpdir`, a name no other process can have, and
  is removed when the JVM ends properly. Note the new location: it was `/tmp` regardless of the
  platform.
- The SQLite test fixture `NorthwindSqlite.fromResource` had the same problem with
  `/tmp/korykiai.sqlite`: processes deleted it under each other, and one that opened it while
  another was still copying found it empty (`missing db /tmp/korykiai.sqlite 0`). Its copy now goes
  to `korykiai-<pid>.sqlite` in `java.io.tmpdir` and is removed when the JVM ends properly.
  `SqliteDatabase.fromResource` is unchanged, so callers that choose their own file are unaffected.

## [0.1.0] - 2026-09-22

Initial release. Publishes thirteen signed artifacts to Maven Central under `ai.koryki.core`.

**The language and the transpiler**

- `koryki-core` — turns KQL and IQL into SQL: the intermediate query model, the rewrite rules, the
  type system and function catalog, the validators, and a JDBC execution layer.
- `koryki-kqlcore` — the KQL grammar and the ANTLR lexer and parser generated from it.

**The dialects**, each rendering the intermediate model as one engine's SQL and adapting its JDBC
driver: `koryki-duckdb`, `koryki-postgresql`, `koryki-oracle`, `koryki-snowflake`, `koryki-trino`,
`koryki-mariadb` (also MySQL), `koryki-mssql` and `koryki-sqlite`. Each brings `koryki-core` with
it at compile scope, so depending on a dialect is enough to compile against both.

**Support**

- `koryki-northwind` — ready-made services for the Northwind sample database, over the catalog and
  data published from [koryki-java/northwind](https://github.com/koryki-java/northwind).
- `koryki-testkit` — the JUnit harness for the shared KQL/IQL fixture corpus.
- `koryki-tools` — build-time documentation tooling and a function-catalog audit.

### Security

The rendered SQL is the security boundary: every value a query carries is written into the
statement as a literal, so the escaping in the renderers is what stands between a query and an
injection.

### Build and release

Java 21. Every jar ships sources, javadoc, `LICENSE` and `NOTICE`, and JAR
specification/implementation manifest attributes; archives are built with fixed timestamps and file
order, so the same commit gives the same bytes. Code is formatted with Spotless
(`google-java-format`, AOSP style) and JaCoCo reports coverage for every module. Releases are built
and signed in CI with an in-memory PGP key and published to Maven Central through the Central
Portal; [`docs/RELEASES.md`](./docs/RELEASES.md) shows how to verify a download against the
signing key.

[Unreleased]: https://github.com/koryki-java/core/compare/v0.6.0...HEAD
[0.6.0]: https://github.com/koryki-java/core/compare/v0.5.1...v0.6.0
[0.5.1]: https://github.com/koryki-java/core/compare/v0.5.0...v0.5.1
[0.4.0]: https://github.com/koryki-java/core/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/koryki-java/core/compare/v0.2.1...v0.3.0
[0.2.1]: https://github.com/koryki-java/core/compare/v0.2.0...v0.2.1
[0.2.0]: https://github.com/koryki-java/core/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/koryki-java/core/releases/tag/v0.1.0
