# Package `ai.koryki.catalog`

`ai.koryki.catalog` provides the two-layer structural and semantic description of a
relational database used by the **koryki** platform.

- The **schema layer** (`schema/`) models the raw database structure: tables, columns,
  types, primary keys, and foreign-key relationships, exactly as they exist in the database.
- The **domain layer** (`domain/`) models the same database at a semantic level: named
  entities, typed attributes. Named links between entities group foreign key relationships with same 
  meaning under a single name.


Higher-level components (the IQL query engine, the SQL renderer, the validator) work
primarily with the domain layer, but resolve physical join columns and table names by
falling back to the schema layer.

## Sub-packages

| Sub-package | Responsibility |
|---|---|
| `schema/` | Raw structural database model — tables, columns, types, PKs, FK relations |
| `domain/` | Semantic domain model — entities, attributes, links and their business metadata, and the words a model gives to the parts of a nested value (`Member`, `Notion`) |
| `types/` | The type model: `TypeDescriptor` (a column's type, with its fields, elements and shape for nested values), the type families and encodings, and `PartNames`, which names the parts of a type in a model's words |

At the catalog root: `SchemaToModel` (below), `MemberNames`, which reads the members and notions of a
model against a column's concept, and `WordingAudit`, which lists what a model has not said in its own
words (see [Members and notions](MEMBERS_AND_NOTIONS.md)).



## Package `ai.koryki.catalog.schema`

Provides a plain Java object graph that represents the physical structure of a relational
database schema. It is the lowest-level representation of "what the database looks like":
table names, column names, data types, nullability, primary-key positions, and foreign-key
relationships between tables. As table and column names might not fit to **IQL** or **KQL** identifiers
we need schema as abstraction layer.



The graph is rooted at `Schema`, which acts as the aggregate root. All access to tables
and relations is mediated through `Schema` instances. The graph is intentionally data-only
(no business logic); validation, join resolution, and query compilation are performed by
consumers in `ai.koryki.iql`.

### Object graph

```
Schema
 ├── List<Table>
 │    └── List<Column>
 └── List<Relation>
      ├── startTable  : String   (table name reference)
      ├── endTable    : String   (table name reference)
      ├── startColumns: List<String>  (column name references)
      └── endColumns  : List<String>  (column name references)
```

> `Relation` references tables and columns by **name string**, not by object reference.
> Resolution back to `Table` / `Column` objects happens at runtime via
> `Schema.linkRelations(...)`.



### Class overview

| Class | Role |
|---|---|
| [`Schema`](#schema) | Aggregate root. Owns all `Table` and `Relation` objects for one database schema. |
| [`Table`](#table) | A single database table with its list of columns. |
| [`Column`](#column) | A single column: name, type information and nullability. |
| [`Relation`](#relation) | A directional foreign-key relationship between two tables (referenced by name). |



### `Schema`

Aggregate root representing an entire database schema. Provides named lookups for tables
and relations and hosts the static `deepCopy` family of methods.

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Technical identifier of the schema (e.g. the database or catalogue name). |
| `label` | `String` | Human-readable display name; may differ from `name` for UI contexts. |
| `comment` | `String` | Short inline comment, typically sourced from `COMMENT ON SCHEMA` DDL metadata. |
| `description` | `String` | Longer free-text description of the schema's purpose; used for documentation and AI-assisted query generation. |
| `tables` | `List<Table>` | Ordered list of tables belonging to this schema. Never `null`. |
| `relations` | `List<Relation>` | Ordered list of foreign-key relations defined across the schema's tables. Never `null`. |



### `Table`

Represents a single database table within a schema. Owns an ordered list of `Column`
objects and provides name-based column lookup.

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Technical table name as it appears in the database. |
| `label` | `String` | Human-readable display name for the table. |
| `comment` | `String` | Short inline comment, typically sourced from `COMMENT ON TABLE` DDL metadata. |
| `description` | `String` | Longer free-text description of the table's purpose. |
| `columns` | `List<Column>` | Ordered list of columns in this table. Never `null`. |
| `primaryKey` | `List<String>` | The columns of the primary key, in key order. Absent when the catalog does not say, empty when the table has none. |
| `uniqueKeys` | `List<List<String>>` | The other keys, each a list of columns. Absent when the catalog says nothing about them. |
| `businessKey` | `List<BusinessKeyColumn>` | The columns by which people know which thing a row is about, see [Business key](#business-key). Absent when the catalog does not say. |
| `nameColumns` | `List<String>` | The columns that name the thing a row is about, in the order they are read (`["last_name", "first_name"]`). A name is no key: two things may share one. Absent when the catalog does not say, empty when such a thing has no name. |
| `indexes` | `List<Index>` | The access paths, see [`Index`](#index). |

#### Keys

```json
"primaryKey" : [ "nr" ],
"uniqueKeys" : [ [ "email" ], [ "country", "tax_id" ] ]
```

A key is a statement about the rows, whether the database enforces it or not, so a view can have one.
Columns are named as the database names them. When the catalog loads, a key that names an unknown column or
one column twice is refused, and so is a primary key with a column declared `nullable`.

**A key that does not hold gives wrong numbers**: a join over a key counts as one that meets at most one
row, and measures are calculated on that proof.

Both kinds serve that proof. To tell rows apart (`count(x)`, `count_distinct(x)`) the primary key is used,
and without one the smallest unique key whose columns are all declared `"nullable" : false`. What differs is the role: the
primary key is the handle of a row, which a reader is not offered to group by, and a unique key is often a name.

In code, ask `Tables.primaryKey`, `Tables.uniqueKeys`, `Tables.identifying` and `Tables.isKey`.

#### Business key

```json
"primaryKey" : [ "store_sk" ],
"businessKey" : [ { "column" : "store_id" }, { "column" : "valid_to", "ordered" : true, "nulls" : "last" } ]
```

The primary key says which row it is, the business key which **thing**: the store with this number, the customer
with that one. It consists of values that people know, and not of a number that only the database uses.

Where a thing has several rows, one for each of its versions, at least one column is `ordered`. The columns without it
say which thing it is, the ordered ones which version: the newest has the highest value, and of several ordered columns
the first counts first. Without an ordered column a thing has one row.

| Field | Type | Description |
|---|---|---|
| `column` | `String` | The column, as the database names it. |
| `ordered` | `Boolean` | `true` when the column orders the versions. It is never guessed from the type: the line number of an order counts up too. |
| `nulls` | `String` | What an ordered column without a value means: `first` is the oldest version, `last` the newest. |

The whole key is a unique key, so it need not be repeated in `uniqueKeys`. When the catalog loads, a business key is
refused that names an unknown column or one twice, that has only ordered columns, that is ordered by a text, that is
ordered by a column declared `nullable` without saying `nulls`, or that says `nulls` for a column that is not ordered.

In code, ask `Tables.thingKey` and `Tables.versionOrder`.


### `Column`

Represents a single column within a table. Carries the column's type information in two
forms (generic and dialect-specific), and its nullability.

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Technical column name as it appears in the database. |
| `label` | `String` | Human-readable display name for the column. |
| `comment` | `String` | Short inline comment, typically sourced from `COMMENT ON COLUMN` DDL metadata. |
| `description` | `String` | Longer free-text description of the column's meaning. |
| `genericType` | `String` | Database-agnostic type name (e.g. `INTEGER`, `VARCHAR`). Used for portability. |
| `dialectType` | `String` | Raw DDL type from the target database (e.g. `nvarchar(15)`, `timestamp(6)`). |
| `nullable` | `Boolean` | Tri-state nullability flag: `true` = nullable, `false` = NOT NULL, `null` = unknown. |


### `Index`

An access path of a table: what the database keeps besides the rows, to find some of them without
reading all. `Table.indexes` is **optional**. A table without it is not a table without indexes, it
is one the catalog says nothing about, and it is written and rendered exactly as before.

The catalog states facts, and no more: the method, the operator class, the keys. What a method can
answer (`=`, a range, containment) differs by database and belongs to its dialect. Nothing may depend
on an index being there for a result to be right: an index only decides between two spellings of the
same question, so a catalog that is out of date makes a query slower and never wrong. That an
index is unique is therefore not said here: it is a key of the table and belongs in `uniqueKeys`. A partial
unique index and one over an expression are no key of the table and are left out there.

| Field | Type | Description |
|---|---|---|
| `name` | `String` | The index's name in the database. |
| `method` | `String` | As the database names it: `btree`, `gin`, `hash`, ... |
| `opclass` | `String` | The operator class of the key where it matters (`jsonb_path_ops`); absent for the default. |
| `keys` | `List<IndexKey>` | In index order. |
| `where` | `String` | The predicate of a partial index. Nothing is rewritten for a partial index. |

An `IndexKey` is a `column`, and for an index on one value inside a JSON column a `path` (the keys that
lead to it, as the query writes them: `t.attrs@color` is `["color"]`) and `as`, the type that value
is cast to (`TEXT`, `INTEGER`). An index on `((attrs ->> 'color'))` has the path `["color"]`; an index
on `attrs` has none.

#### What is done with it

On PostgreSQL, `t.attrs@color = 'red'` on a map of text is asked as `attrs @> '{"color":"red"}'` when
the table has a GIN index over `attrs`, and several such comparisons of one column are one containment.
It stays `attrs ->> 'color' = 'red'` when the table has an index of its own on `color`, when the
comparison is under a negation or inside an expression that is a value, when the key is not one key of
the map, and always when the catalog has no `indexes`. The reasons are in `JsonContainment`.

`PostgresqlIndexes` reads the indexes of a table from the database into this form. An index with a key
it does not understand is left out, which is the safe direction.

### `Relation`

Represents a directional foreign-key relationship between two tables. Tables and columns
are referenced by **name string**, not by object reference; resolution to live `Table` /
`Column` instances is performed at runtime by `Schema.linkRelations(...)`.

Composite foreign keys (where multiple columns participate) are supported via the parallel
`startColumns` / `endColumns` lists.

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Technical name of the FK constraint or relation (e.g. the database constraint name). |
| `comment` | `String` | Short inline comment for the relation. |
| `description` | `String` | Longer free-text description of the relationship's business meaning. |
| `startTable` | `String` | Name of the FK source table (the table that holds the foreign key columns). |
| `endTable` | `String` | Name of the FK target table (the table being referenced). |
| `startColumns` | `List<String>` | Ordered list of FK column names on the source (`startTable`) side. Parallel to `endColumns`. |
| `endColumns` | `List<String>` | Ordered list of referenced column names on the target (`endTable`) side. Parallel to `startColumns`. |
| `symmetric` | `boolean` | When `true`, the relationship is considered bidirectional; the start/end distinction is not significant for join resolution. |


# Package `ai.koryki.catalog.domain`

`ai.koryki.catalog.domain` is the **semantic layer** of the scaffold. It mirrors the
physical structure of `ai.koryki.catalog.schema` but replaces database-centric concepts
with business-oriented domain concepts and may be restricted to a subset:

| Schema layer | Domain layer |
|---|---|
| `Schema` | `Model` |
| `Table` | `Entity` |
| `Column` | `Attribute` |
| `Relation` | `Link` |

The key addition over the schema layer is a **name-override** mechanism: each domain object
optionally carries a physical name (`Entity.table`, `Attribute.column`) that decouples the
business-facing name used in queries from the actual database identifier. `Model.getTable()`
and `Model.getColumn()` use these overrides to translate domain names back to physical names
for SQL rendering.


The `SchemaToModel` adapter (at the catalog root) bridges the two layers:
`SchemaToModel.convert(Schema)` converts an entire `Schema` object graph into a `Model`
object graph, mapping `Table → Entity`, `Column → Attribute`, and `Relation → Link`.
Keeping the converter out of both packages lets `domain` and `schema` stay independent.



## Object graph

```
Model
 ├── List<Entity>
 │    ├── table      : String          (physical table name override)
 │    └── List<Attribute>
 │         └── column : String         (physical column name override)
 └── List<Link>
      ├── relation   : String          (single schema Relation name reference)
      ├── relations  : List<String>    (multiple schema Relation name references)
      ├── nature     : String          ("inverse" = swap start/end during resolution)
      └── base       : String
```

> `Link` references schema relations by **name string**, not by object reference.
> Resolution to physical join columns happens at runtime via `Schema.linkRelations(...)`
> in combination with `Model.getTable()`.



## Class overview

| Class | Role |
|---|---|
| [`Model`](#model) | Aggregate root. Owns all `Entity` and `Link` objects for one domain model. |
| [`Entity`](#entity) | A single domain entity, optionally mapped to a differently-named physical table. |
| [`Attribute`](#attribute) | A single domain attribute, optionally mapped to a differently-named physical column. |
| [`Link`](#link) | A named domain relationship between entities, resolved to schema FK relations at runtime. |



### `Model`

Aggregate root representing the semantic domain model. Mirrors `Schema` from the schema
layer. Provides name-based lookups for entities and links, and two name-resolution helpers
used by the SQL renderer:

- `getTable(String entity)` — resolves a domain entity name to its physical table name,
  using `Entity.table` if set, otherwise falling back to the entity name itself.
- `getColumn(String entity, String attribute)` — resolves a domain attribute name to its
  physical column name, using `Attribute.column` if set, otherwise falling back to the
  attribute name itself.

Also hosts the static `deepCopy` family of methods for model-to-model cloning
(schema-to-model conversion now lives in the `SchemaToModel` adapter at the catalog root).

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Name of the domain model. |
| `label` | `String` | Human-readable display name; may differ from `name` for UI contexts. |
| `comment` | `String` | Short inline comment for the model. |
| `description` | `String` | Longer free-text description of the model's purpose. |
| `table` | `String` | Declared field; not exposed via getter/setter — effectively unused at this time. |
| `entities` | `List<Entity>` | Ordered list of domain entities belonging to this model. Never `null`. |
| `links` | `List<Link>` | Ordered list of domain links defined across the model's entities. Never `null`. |



### `Entity`

Represents a single domain entity within a model. Mirrors `Table` from the schema layer.
Owns an ordered list of `Attribute` objects and provides name-based attribute lookup.

The optional `table` field decouples the domain entity name (used in IQL queries) from the
physical database table name. When `table` is set, `Model.getTable()` returns `table`
instead of `name`.

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Domain name of the entity, as used in IQL queries. |
| `label` | `String` | Human-readable display name for the entity. |
| `comment` | `String` | Short inline comment for the entity. |
| `description` | `String` | Longer free-text description of the entity's business meaning. |
| `table` | `String` | Physical table name override. When set, used by `Model.getTable()` instead of `name` to resolve the database table. |
| `attributes` | `List<Attribute>` | Ordered list of attributes belonging to this entity. Never `null`. |



### `Attribute`

Represents a single domain attribute within an entity. Mirrors `Column` from the schema
layer, but carries only business metadata — no type information, nullability, or primary-key
position.

The optional `column` field decouples the domain attribute name (used in IQL queries) from
the physical database column name. When `column` is set, `Model.getColumn()` returns
`column` instead of `name`.

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Domain name of the attribute, as used in IQL queries. |
| `label` | `String` | Human-readable display name for the attribute. |
| `comment` | `String` | Short inline comment for the attribute. |
| `description` | `String` | Longer free-text description of the attribute's business meaning. |
| `column` | `String` | Physical column name override. When set, used by `Model.getColumn()` instead of `name` to resolve the database column. |



### `Link`

Represents a named domain relationship between entities. Mirrors `Relation` from the schema
layer, but operates at the semantic level: it carries a domain-facing name used in IQL
`JOIN` clauses and references one or more schema `Relation` objects by name for physical
join column resolution.

Unlike `Relation`, `Link` does not carry `startTable`, `endTable`, `startColumns`, or
`endColumns` directly. These are resolved at runtime by looking up the referenced schema
`Relation` objects via `Schema.linkRelations(...)`.

#### Fields

| Field | Type | Description |
|---|---|---|
| `name` | `String` | Domain name of the link, as used in IQL `JOIN` clauses. |
| `label` | `String` | Human-readable display name for the link. |
| `comment` | `String` | Short inline comment for the link. |
| `description` | `String` | Longer free-text description of the relationship's business meaning. |
| `nature` | `String` | Directionality hint. `"inverse"` causes the resolver to swap the start/end table roles when matching against the referenced schema `Relation`. |
| `relation` | `String` | Name of a single schema `Relation` this link maps to. Used when the link resolves to exactly one FK constraint. Mutually exclusive with `relations`. |
| `relations` | `List<String>` | Names of multiple schema `Relation` objects this link may resolve to. Used when one domain link spans or may match several FK constraints. Mutually exclusive with `relation`. |
| `base` | `String` | Base entity name hint used during link resolution to identify the owning side of the relationship. |


### Coupling `Model` to `Schema`


#### `Model`

Entity names an attribute names must fit **IQL** and **KQL** identifier rules and also support internationalization:


    {
      "name" : "vdsession",
      "label" : "Sessionsicht",
      "table" : "v$session",
      "attributes" : [ {
        "name" : "benutzer",     ←     internationalization !
        "label" : "Benutzer",
        "column" : "username"
      }, {
        "name" : "serial",
        "label" : "Serial",
        "column" : "serial#"
      }, {
        "name" : "sid",
        "label" : "SID",
        "column" : "SID"
      } ]
    }

#### `Schema`

Inside schema definition we will write:

    {
      "name" : "v$session",
      "label" : "Session-view",
      "columns" : [ {
        "name" : "username",
        "label" : "Username",
        "genericType" : "TEXT",
        "dialectType" : "character varying",
        "nullable" : false
      }, {
        "name" : "serial#",
        "label" : "Serial",
        "genericType" : "TEXT",
        "dialectType" : "character varying",
        "nullable" : false
      }, {
        "name" : "SID",
        "label" : "SID",
        "genericType" : "TEXT",
        "dialectType" : "character varying",
        "nullable" : false
      } ],
      "primaryKey" : [ "SID" ]
    }

Depending on database dialect we also need to care about upper/lower case or quoting.


## Relations with a condition

A relation joins two tables on equal columns (`startColumns`, `endColumns`). A relation can instead
carry a `condition`, for a join on a range or any comparison of columns:

```json
{
  "name": "fk_emp_salgrade",
  "startTable": "emp",
  "endTable": "salgrade",
  "startColumns": [],
  "endColumns": [],
  "condition": "start.sal BETWEEN end.losal AND end.hisal"
}
```

The condition is a conjunction of comparisons, `start.<column> <op> end.<column>` with `op` one of `=`,
`<>`, `<`, `<=`, `>`, `>=`, and `BETWEEN` as shorthand for two of them. It names the columns of the two
tables and nothing else: no `OR`, no functions, no literals. A relation with a condition has no start and
end columns: the equalities, if any, are written into the condition (`start.mgr = end.empno AND ...`).
That is on purpose. A reader that does not know `condition` ignores it, and a relation without columns
renders as a join without a condition, which the database refuses; equality columns next to a condition
would be rendered alone and give wrong rows without a sign. The catalog loader refuses a condition that
cannot be read, one that names a column the table does not have, and one next to start or end columns.

A link over such a relation is used like any other (`e VIA same_grade salgrade s`), in either direction.
It joins entities, not blocks. A relation with neither columns nor a condition is a cross join.


## Default links

A query that joins two entities without `VIA` (`FIND employees e, orders o`) takes the one link the
pair has. That stops working the day a second link between the same tables is added: every such query
becomes ambiguous. A link can therefore be flagged as the default of its pair in the model:

```json
{ "name": "same_department", "default": true, "relations": ["fk_emp_dept"] }
```

- No `VIA`: the default link of the pair is used; without one, the pair's only link, as before.
- At most one default per pair of tables (in either direction), and none over a relation with a
  condition: a join like that is always written out with `VIA`.
- A relation with a condition is never found by its tables alone, flagged or not. Adding one to a
  catalog changes no query that does not name it.
- A pair with several links and no default is not an error, but `LinkDefaults.pairsWithoutDefault()`
  lists them. The checks run when the resolver is built (`new LinkResolver(...)`), whichever way the
  schema and the model were made.
- The ambiguity error names the links to choose from.

A default is a silent choice. Generated queries should still write `VIA`.
