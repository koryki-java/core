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
package ai.koryki.oracle.iql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.catalog.domain.Attribute;
import ai.koryki.catalog.domain.Entity;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.iql.LinkResolver;
import ai.koryki.jdbc.ListResult;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.Headers;
import ai.koryki.oracle.OracleDatabase;
import ai.koryki.oracle.OracleUnavailable;
import ai.koryki.oracle.northwind.NorthwindOracle;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/** What a mixed-case name is actually stored as, and what the catalog therefore has to say. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@OracleUnavailable
class MixedCaseNameOracleTest {

    /** Created WITHOUT quotes. Oracle folds it, so this is not the name it ends up under. */
    private static final String WRITTEN_BARE = "koryki_test_Amount";

    /** The name the one above is actually stored as. */
    private static final String STORED_BARE = "KORYKI_TEST_AMOUNT";

    /** Created WITH quotes, and therefore stored as typed. */
    private static final String WRITTEN_QUOTED = "koryki_test_Revenue";

    private static Connection connection;

    @BeforeAll
    void createBothTables() throws Exception {
        connection = NorthwindOracle.connection();
        drop();
        try (Statement s = connection.createStatement()) {
            s.execute("CREATE TABLE " + WRITTEN_BARE + " (quantity NUMBER(10,2))");
            s.execute("INSERT INTO " + WRITTEN_BARE + " VALUES (19.99)");
            s.execute("CREATE TABLE \"" + WRITTEN_QUOTED + "\" (\"Quantity\" NUMBER(10,2))");
            s.execute("INSERT INTO \"" + WRITTEN_QUOTED + "\" VALUES (5.50)");
        }
    }

    @AfterAll
    void dropBothTables() throws Exception {
        if (connection != null) {
            drop();
            connection.close();
        }
    }

    private void drop() {
        for (String ddl :
                List.of("DROP TABLE " + WRITTEN_BARE, "DROP TABLE \"" + WRITTEN_QUOTED + "\"")) {
            try (Statement s = connection.createStatement()) {
                s.execute(ddl);
            } catch (SQLException ignored) {
            }
        }
    }

    @Test
    void oracleFoldsABareNameAndKeepsAQuotedOne() throws Exception {
        assertTrue(
                exists(STORED_BARE),
                "a bare mixed-case name should be stored folded up, as " + STORED_BARE);
        assertTrue(exists(WRITTEN_QUOTED), "a quoted name should be stored exactly as typed");
    }

    /** A catalog holding the stored spelling reaches the table; that is the contract working. */
    @Test
    void theStoredSpellingIsWhatResolves() throws Exception {
        assertEquals(
                1,
                rows(catalog(STORED_BARE, "quantity", "QUANTITY")),
                "the catalog carrying the stored spelling should reach the table");
    }

    /** The same table under the spelling somebody would naturally write is not found. */
    @Test
    void theSpellingFromTheCreateStatementDoesNot() {
        assertTrue(
                fails(catalog(WRITTEN_BARE, "quantity", "quantity")),
                "a catalog holding the unfolded spelling should not reach the folded table");
    }

    @Test
    void aQuotedCreatedNameAnswersToItsLiteralSpelling() throws Exception {
        assertEquals(1, rows(catalog(WRITTEN_QUOTED, "quantity", "Quantity")));
    }

    private boolean exists(String table) throws SQLException {
        try (Statement s = connection.createStatement();
                ResultSet rs =
                        s.executeQuery(
                                "SELECT table_name FROM user_tables WHERE table_name = '"
                                        + table
                                        + "'")) {
            return rs.next();
        }
    }

    private int rows(LinkResolver resolver) throws Exception {
        return engine(resolver)
                .executeKQL("FIND t x FETCH x.quantity", ListResult::new)
                .getRows()
                .size();
    }

    private boolean fails(LinkResolver resolver) {
        try {
            engine(resolver).executeKQL("FIND t x FETCH x.quantity", ListResult::new);
            return false;
        } catch (Exception expected) {
            return true;
        }
    }

    private Engine<Headers, ListResult<Headers>> engine(LinkResolver resolver) throws Exception {
        OracleDatabase<ListResult<Headers>> database =
                new OracleDatabase<>("mixedcase", NorthwindOracle.connection());
        return EngineBuilder.headers(
                        database, resolver, () -> new SqlQueryRenderer(ZoneId.of("UTC")))
                .build();
    }

    private static LinkResolver catalog(
            String physicalTable, String modelColumn, String physicalColumn) {

        Column column = new Column(physicalColumn);
        Concept concept = new Concept();
        concept.setTypeFamily("DECIMAL");
        concept.setDialectType("DECIMAL(10,2)");
        column.setConcept(concept);

        Table table = new Table(physicalTable);
        table.setColumns(new ArrayList<>(List.of(column)));

        Schema schema = new Schema("mixedcase");
        schema.setTables(new ArrayList<>(List.of(table)));
        schema.setRelations(new ArrayList<>());

        Attribute attribute = new Attribute(modelColumn);
        attribute.setColumn(physicalColumn);

        Entity entity = new Entity("t");
        entity.setTable(physicalTable);
        entity.setAttributes(new ArrayList<>(List.of(attribute)));

        Model model = new Model("mixedcase");
        model.setEntities(new ArrayList<>(List.of(entity)));
        model.setLinks(new ArrayList<>());

        return new LinkResolver(Locale.ENGLISH, schema, model, true);
    }
}
