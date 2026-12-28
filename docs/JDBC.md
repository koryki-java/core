# Package `ai.koryki.jdbc`

A thin abstraction layer over JDBC that separates SQL execution from result consumption.
The execution side prepares and runs statements; the consumer side decides what to do with
the rows — accumulate in memory, stream to CSV, or stream to XML.

The execution side is not tied to JDBC: a `Database` may just as well be a service that takes one
statement and returns rows. See [A database that is not JDBC](#a-database-that-is-not-jdbc).



## Type hierarchy

```
AutoCloseable
  └── ResultConsumer<D extends ResultInfo>          base consumer
        └── ResultProcessor<D extends ResultInfo>   adds row-by-row append
              ├── ListResult<D>                     in-memory accumulator
              ├── CSVFileResult<D>                  streaming CSV writer
              └── XMLFileResult<D>                  streaming XML writer

Database<C extends ResultConsumer<?>>               execution contract
  ├── JdbcDatabase<C extends ResultProcessor<?>>    JDBC implementation
  └── (any other)                                   implements executeInto only

ResultInfo                                          what is known about a result before a row is read
  ├── columns()   List<? extends ColumnInfo>        single-column metadata
  └── rowGrain()  RowGrain                          what one row stands for
SQLType                                             package-private JDBC type code enum
```



## What is known about a result

A result is described as a whole, by a `ResultInfo`: its columns, and by its `RowGrain` what one row
stands for. The grain is a statement of its own and not a mark on the columns, because the key of a row
can be known although the query does not return it. `toldApartBy` takes positions in `columns()`,
counted from 0. Where nothing was derived it is `RowGrain.UNKNOWN`, never `null`.

There is one type parameter, `D extends ResultInfo`, from `Generator` and `Engine` down to the
processors. An implementation narrows the return types to its own, and nobody needs a cast:

```java
record Findings(List<Finding> columns, ResultGrain rowGrain) implements ResultInfo {}

Engine<Findings, ListResult<Findings>> engine = ...;
engine.analyze(kql).rowGrain();                                      // a ResultGrain
engine.executeKQL(kql, ListResult::new).getInfo().columns().get(0);  // a Finding
```

Of a single column a `ColumnInfo` says each thing in one place:

| Method | What it says | Default |
|---|---|---|
| `getHeader`, `getAlias` | The heading for a reader, and the name in the query | `null` |
| `getMetric` | The figure the column is the value of: its name (`orders.revenue`), its label for a reader, and whether it is defined or only recognized by its formula | `null` |
| `getTypeDescriptor` | What form a value has and how it is stored | `null` |
| `getQuantity` | What the values measure, and in which unit | `Quantity.UNKNOWN` |
| `getPresentation` | How a value is shown, decimal places included | `null` |
| `getGrain`, `isCyclic` | The step of time a value stands for, and whether it comes again, as the month of the year does | `null`, `false` |
| `getOrder` | Place and direction in the ORDER of the query | `null` |
| `isSplit` | Whether the question split its result by the column | `false` |

Core fills in the header and the type. The rest is for an analysis to conclude, and an implementation
overrides what it knows.

A unit in the type encoding (`INTERVAL:DAYS`, `EPOCH:MILLIS`) is one of storage. An INTERVAL column has
no unit in its quantity, since each value carries its own. Whether two figures can share an axis is asked
with `Quantity.comparableWith`: it takes the same dimension and the same unit, so euros and dollars
cannot.

`ai.koryki.kql.Headers` is the plain one: header and type of every column, and an unknown grain. An
engine takes the function that makes the description, `Function<KQLTranspiler, D>`: `Headers::of`, or
one's own.

SQL that is run directly is not analyzed. `Engine.runSql` returns a result described by
`ResultInfo.NONE`: no columns, unknown grain. After `executeSQL`, `getInfo()` is `null`, since nobody can
make a `D` there. `getColumns()` is empty in both cases and never `null`.


## Execution flow

```
Database.execute(sql, Supplier<C>)       creates C via supplier, try-with-resources
  └─→ Database.executeInto(sql, C)       ←     primary entry point, the one Engine calls
        JDBC (the default implementation):
        └─→ prepares PreparedStatement
              └─→ execute(PreparedStatement, C)
                    ResultSet → processor.metadata(meta)
                    for each row:
                      read columns → List<Object>    date/time normalised to java.time
                      processor.append(row)    ←     return false to stop early
        not JDBC (overrides executeInto):
        └─→ whatever the service does; each row → processor.append(row)
          returns C
```

`Engine` only ever calls `executeInto`, unless the caller passes a `Consumer<Statement>` to
configure the JDBC statement — that hook needs a statement, so it goes the JDBC route and a database
that has none refuses it with an `UnsupportedOperationException`.


## A database that is not JDBC

Implement `executeInto(String sql, C processor)` and `close()`; the two methods that take JDBC types
(`execute(String, Consumer<PreparedStatement>)` and `execute(PreparedStatement, C)`) are defaults
that refuse, so there is nothing to fake. Declare `C extends ResultProcessor<?>`, as `JdbcDatabase`
does.

What the implementation owes the processor:

- **Rows** — call `append` once per row, in column order, and stop when it returns `false`.
- **Values** as the read layer's own types: `String`, `Long`, `Double`, `BigDecimal`, `Boolean` and
  the `java.time` classes. A source that only has text — JSON dates, decimals as strings — is
  converted by the type the column has (`ColumnInfo.getTypeDescriptor()`), not by guessing from the
  value.
- **Columns** come from `processor.getColumns()`, which `Engine.executeKQL` fills from the query
  before the first row. `ResultProcessor.metadata` takes a `ResultSetMetaData` and is never called.
  A raw `executeSQL` has no columns here, and so no types.

The entry point is called `executeInto` and is not an overload of `execute`: `ResultConsumer` has a
single abstract method, so `execute(sql, ListResult::new)` would fit `execute(String, C)` as well as
`execute(String, Supplier<C>)` and stop compiling.

Whether two calls may overlap is the database's to say: `allowsConcurrentExecution()`, `false` by
default. A `JdbcDatabase` wraps one connection, and statements in parallel on one connection are not
safe, so its callers serialize. A database that takes one statement per call and keeps nothing
between two — a stateless service — overrides it with `true`, and its callers stop queuing behind
each other. It says nothing about the processors: every call brings its own. Nor does it make the
rest of a call safe: calls that overlap must each render on a renderer of their own, because a
renderer keeps what it renders in fields. An `Engine` built from a renderer supplier does that by
itself; one built from a renderer instance does not (see
[IQL.md](IQL.md#a-renderer-is-for-one-caller-at-a-time)). The lock this flag takes away is what used
to hide that.


## Class overview

| Type | Kind | Role |
|---|---|---|
| `Database<C>` | interface | Contract for SQL execution. `executeInto(sql, C)` is the entry point every implementation offers; `execute(sql, Supplier<C>)` creates the processor for one call. The JDBC methods are optional defaults. |
| `JdbcDatabase<C>` | class | `Database` backed by a `java.sql.Connection`; normalises date/time types. |
| `ResultInfo` | interface | What is known about a result: its columns and its `RowGrain`. |
| `RowGrain` | interface | What one row stands for: known, a single row, which columns tell the rows apart. |
| `ResultConsumer<D>` | interface | Base consumer: receives the `ResultInfo`; lifecycle via `AutoCloseable`. |
| `ResultProcessor<D>` | interface | Extends `ResultConsumer`; adds per-row `append()` and `formatRow()` helper. |
| `ColumnInfo` | interface | Single-column metadata: header, type, cell-to-string formatting, and what an analysis concluded about the column. |
| `ListResult<D>` | class | Accumulates all rows in memory; renders to CSV string on demand. |
| `CSVFileResult<D>` | class | Streams each row immediately to a CSV file as it arrives. |
| `XMLFileResult<D>` | class | Streams each row immediately to an XML file (`<Result><Row><Cell>`). |



