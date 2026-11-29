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
package ai.koryki.iql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.catalog.CatalogLoader;
import ai.koryki.catalog.SchemaCopy;
import ai.koryki.catalog.TableNames;
import ai.koryki.catalog.Tables;
import ai.koryki.catalog.domain.Attribute;
import ai.koryki.catalog.domain.Entity;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Relation;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.catalog.schema.TableIdentifier;
import ai.koryki.kql.KQLTranspiler;
import java.io.File;
import java.nio.file.Files;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The qualifier of a table: its own parts in front of it, over the schema's prefix; and the
 * identity it makes, which relations and entities refer to.
 */
class TableQualifierTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final String DB = "/ai/koryki/databases/northwind";
    private static final String MODEL = DB + "/model";
    private static final String JOIN =
            "FIND customers c, c orders o FETCH c.company_name, o.order_id";
    private static final String ONE = "FIND customers c FETCH c.company_name";

    /** A catalog of its own, that a test may change. */
    private static final class Catalog {
        final Schema db = CatalogLoader.db(DB);
        final Model model = CatalogLoader.model(MODEL, Locale.ENGLISH);

        Table table(String name) {
            return db.getTables().stream()
                    .filter(t -> t.getName().equals(name))
                    .findFirst()
                    .orElseThrow();
        }

        /**
         * Gives a table a qualifier. Its identity changes with it, and what refers to the table by
         * the old one -- its entity, the relations -- has to follow, as an author's catalog does.
         */
        Catalog qualify(String name, String... parts) {
            Table t = table(name);
            TableIdentifier before = Tables.identifier(t);
            t.setQualifier(List.of(parts));
            for (Entity e : model.getEntities()) {
                if (Tables.identifier(e).equals(before)) {
                    e.setTableQualifier(List.of(parts));
                }
            }
            for (Relation r : db.getRelations()) {
                if (Tables.startIdentifier(r).equals(before)) {
                    r.setStartQualifier(List.of(parts));
                }
                if (Tables.endIdentifier(r).equals(before)) {
                    r.setEndQualifier(List.of(parts));
                }
            }
            return this;
        }

        LinkResolver resolver() {
            return new LinkResolver(Locale.ENGLISH, db, model, true);
        }
    }

    private static String sql(LinkResolver resolver, SqlDialect dialect, String kql) {
        return KQLTranspiler.builder(kql, resolver)
                .functions(dialect.getFunctionRenderer())
                .build()
                .getSql(new SqlQueryRenderer(dialect, UTC));
    }

    private static String sql(LinkResolver resolver, String kql) {
        return sql(resolver, DuckdbBaseDialect.INSTANCE, kql);
    }

    @Test
    void aTablesOwnQualifierIsWrittenInFront() {
        String sql = sql(new Catalog().qualify("customers", "crm").resolver(), JOIN);

        assertTrue(sql.contains("crm.customers c"), sql);
        assertFalse(sql.contains(".orders"), "the other table has none: " + sql);
    }

    @Test
    void theQualifierHasSeveralPartsEachWrittenAsOneName() {
        String sql = sql(new Catalog().qualify("customers", "main db", "crm").resolver(), ONE);

        assertTrue(sql.contains("\"main db\".crm.customers c"), sql);
    }

    @Test
    void aDotInAPartIsPartOfItsName() {
        String sql = sql(new Catalog().qualify("customers", "a.b").resolver(), ONE);

        assertTrue(sql.contains("\"a.b\".customers c"), sql);
    }

    @Test
    void aTablesQualifierWinsOverTheSchemasPrefix() {
        Catalog c = new Catalog();
        c.db.setSchemaPrefix("sales");
        String sql = sql(c.qualify("customers", "crm").resolver(), JOIN);

        assertTrue(sql.contains("crm.customers c"), sql);
        assertTrue(sql.contains("sales.orders o"), sql);
        assertFalse(sql.contains("sales.customers"), sql);
    }

    @Test
    void anEmptyQualifierIsNoneEvenUnderAPrefix() {
        Catalog c = new Catalog();
        c.db.setSchemaPrefix("sales");
        c.table("customers").setQualifier(List.of());
        String sql = sql(c.resolver(), JOIN);

        assertFalse(sql.contains("sales.customers"), sql);
        assertTrue(sql.contains("sales.orders o"), sql);
    }

    @Test
    void aBlockIsNeverQualified() {
        String sql =
                sql(
                        new Catalog().qualify("customers", "crm").resolver(),
                        "WITH b AS (FIND customers c FETCH c.company_name) FIND b x FETCH"
                                + " x.company_name");

        assertTrue(sql.contains("crm.customers c"), sql);
        assertFalse(sql.contains("crm.b"), sql);
    }

    /** One name in front of a table is all Oracle, MariaDB and SQLite write. */
    @Test
    void aDialectRefusesAQualifierDeeperThanItWrites() {
        SqlDialect shallow =
                new DuckdbBaseDialect() {
                    @Override
                    public int maxQualifierParts() {
                        return 1;
                    }
                };
        LinkResolver deep = new Catalog().qualify("customers", "db", "crm").resolver();

        KorykiaiException e = assertThrows(KorykiaiException.class, () -> sql(deep, shallow, ONE));
        assertTrue(e.getMessage().contains("customers"), e.getMessage());
        assertTrue(e.getMessage().contains("at most 1"), e.getMessage());
        assertTrue(
                sql(new Catalog().qualify("customers", "crm").resolver(), shallow, ONE)
                        .contains("crm.customers c"));
    }

    @Test
    void aHostilePartIsQuotedAsOneName() {
        String sql =
                sql(new Catalog().qualify("customers", "x\"; DROP TABLE t; --").resolver(), ONE);

        assertTrue(sql.contains("\"x\"\"; DROP TABLE t; --\".customers c"), sql);
    }

    @Test
    void aBlankPartIsRefused() {
        Catalog c = new Catalog();
        c.table("orders").setQualifier(List.of("ok", " "));
        assertThrows(KorykiaiException.class, () -> TableNames.check(c.db));

        Catalog d = new Catalog();
        d.table("orders").setQualifier(List.of(""));
        assertThrows(KorykiaiException.class, d::resolver);
    }

    @Test
    void theQualifierSurvivesACopyAndAJsonRoundTrip() throws Exception {
        Catalog c = new Catalog();
        c.qualify("orders", "a", "b");
        c.table("customers").setQualifier(List.of());

        Schema copy = SchemaCopy.deepCopy(c.db);
        assertEquals(
                List.of("a", "b"),
                Tables.find(copy, new TableIdentifier(List.of("a", "b"), "orders"))
                        .orElseThrow()
                        .getQualifier());
        assertEquals(List.of(), Tables.find(copy, "customers").orElseThrow().getQualifier());
        assertNull(Tables.find(copy, "products").orElseThrow().getQualifier());

        File file = File.createTempFile("schema", ".json");
        file.deleteOnExit();
        ai.koryki.catalog.Util.write(c.db, file);
        Schema back = CatalogLoader.readSchemaJson(Files.readString(file.toPath()));
        assertEquals(
                List.of("a", "b"),
                Tables.find(back, new TableIdentifier(List.of("a", "b"), "orders"))
                        .orElseThrow()
                        .getQualifier());
        assertEquals(List.of(), Tables.find(back, "customers").orElseThrow().getQualifier());
        assertNull(Tables.find(back, "products").orElseThrow().getQualifier());
        assertTrue(
                back.getRelations().stream()
                        .anyMatch(
                                r ->
                                        r.getStartTable().equals("orders")
                                                        && List.of("a", "b")
                                                                .equals(r.getStartQualifier())
                                                || r.getEndTable().equals("orders")
                                                        && List.of("a", "b")
                                                                .equals(r.getEndQualifier())));
    }

    @Test
    void theIdentifierOfATableIsItsOwnQualifierAndName() {
        Table plain = new Table("orders");
        assertEquals(new TableIdentifier(List.of(), "orders"), Tables.identifier(plain));
        Table empty = new Table("orders");
        empty.setQualifier(List.of());
        assertEquals(Tables.identifier(plain), Tables.identifier(empty));

        Table t = new Table("orders");
        t.setQualifier(List.of("db", "sales"));
        assertEquals(new TableIdentifier(List.of("db", "sales"), "orders"), Tables.identifier(t));
        assertEquals("db.sales.orders", Tables.text(Tables.identifier(t)));
    }

    /** No string is built to compare: a dot in a part or a name cannot make two tables one. */
    @Test
    void aDotInAPartDoesNotMakeTwoTablesOne() {
        Table a = new Table("orders");
        a.setQualifier(List.of("x.y"));
        Table b = new Table("orders");
        b.setQualifier(List.of("x", "y"));
        Table c = new Table("y.orders");
        c.setQualifier(List.of("x"));

        assertFalse(Tables.identifier(a).equals(Tables.identifier(b)));
        assertFalse(Tables.identifier(b).equals(Tables.identifier(c)));
        Schema s = new Schema("s");
        s.addTable(a);
        s.addTable(b);
        s.addTable(c);
        TableNames.check(s);
    }

    @Test
    void aRelationAndAnEntityNameTheirTableByQualifierAndName() {
        Relation r = new Relation("r");
        r.setStartTable("orders");
        r.setStartQualifier(List.of("a"));
        r.setEndTable("customers");
        assertEquals(new TableIdentifier(List.of("a"), "orders"), Tables.startIdentifier(r));
        assertEquals(new TableIdentifier(List.of(), "customers"), Tables.endIdentifier(r));

        Entity e = new Entity("archived");
        e.setTable("orders");
        e.setTableQualifier(List.of("a"));
        assertEquals(Tables.startIdentifier(r), Tables.identifier(e));
        // without a table the entity's own name is the table's
        assertEquals(new TableIdentifier(List.of(), "x"), Tables.identifier(new Entity("x")));
    }

    /** The prefix is the same for every table; it tells none of them apart. */
    @Test
    void theSchemasPrefixIsNotPartOfTheIdentity() {
        Catalog c = new Catalog();
        c.db.setSchemaPrefix("sales");
        assertTrue(Tables.find(c.db, "orders").isPresent());
    }

    @Test
    void twoTablesOfOneNameInTwoSchemasAreTwoTables() {
        Catalog c = new Catalog();
        c.qualify("orders", "live");
        Table archive = SchemaCopy.deepCopy(c.table("orders"));
        archive.setQualifier(List.of("archive"));
        c.db.getTables().add(archive);
        Entity orders = c.model.getEntity("orders").orElseThrow();
        Entity archived = new Entity("archived_orders");
        archived.setTable("orders");
        archived.setTableQualifier(List.of("archive"));
        for (Attribute a : orders.getAttributes()) {
            archived.getAttributes().add(a);
        }
        c.model.getEntities().add(archived);
        LinkResolver r = c.resolver();

        assertTrue(sql(r, "FIND archived_orders a FETCH a.order_id").contains("archive.orders a"));
        assertTrue(sql(r, "FIND orders o FETCH o.order_id").contains("live.orders o"));
        assertEquals("orders", r.getPhysicalTable("archived_orders").orElseThrow());
        assertEquals(
                new TableIdentifier(List.of("archive"), "orders"),
                r.getTableIdentifier("archived_orders").orElseThrow());
    }

    @Test
    void twoTablesOfOneIdentityAreRefused() {
        Catalog c = new Catalog();
        c.db.getTables().add(SchemaCopy.deepCopy(c.table("orders")));
        KorykiaiException e = assertThrows(KorykiaiException.class, () -> TableNames.check(c.db));
        assertTrue(e.getMessage().contains("orders"), e.getMessage());

        // the same name under two qualifiers is fine; under the same one it is not
        Catalog ok = new Catalog();
        ok.table("orders").setQualifier(List.of("a"));
        Table other = SchemaCopy.deepCopy(ok.table("orders"));
        other.setQualifier(List.of("b"));
        ok.db.getTables().add(other);
        TableNames.check(ok.db);
        other.setQualifier(List.of("a"));
        assertThrows(KorykiaiException.class, () -> TableNames.check(ok.db));
    }
}
