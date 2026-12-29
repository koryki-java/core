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
package ai.koryki.snowflake.iql;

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
import ai.koryki.snowflake.SnowflakeDatabase;
import ai.koryki.snowflake.SnowflakeUnavailable;
import ai.koryki.snowflake.northwind.NorthwindSnowflake;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/** A table Snowflake can only hold under quotes, queried through the engine. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SnowflakeUnavailable
class HostileNameSnowflakeTest {

    private static final String TABLE = "koryki test Revenue 2026";

    private static Connection connection;

    @BeforeAll
    void createTheTable() throws Exception {
        connection = NorthwindSnowflake.connection();
        try (Statement s = connection.createStatement()) {
            s.execute(
                    "CREATE OR REPLACE TABLE \""
                            + TABLE
                            + "\" "
                            + "(\"Order Date\" DATE, \"order\" VARCHAR, \"Amount\" NUMBER(10,2))");
            s.execute(
                    "INSERT INTO \""
                            + TABLE
                            + "\" VALUES "
                            + "('2026-03-01', 'A-1', 19.99), ('2026-03-02', 'A-2', 5.50)");
        }
    }

    @AfterAll
    void dropTheTable() throws Exception {
        if (connection != null) {
            try (Statement s = connection.createStatement()) {
                s.execute("DROP TABLE IF EXISTS \"" + TABLE + "\"");
            }
            connection.close();
        }
    }

    @Test
    void snowflakeStoresAQuotedNameVerbatim() throws Exception {
        try (Statement s = connection.createStatement();
                ResultSet rs =
                        s.executeQuery(
                                "SELECT table_name FROM information_schema.tables "
                                        + "WHERE table_name = '"
                                        + TABLE
                                        + "'")) {
            assertTrue(rs.next(), "the table should be there under its literal name");
            assertEquals(
                    TABLE,
                    rs.getString(1),
                    "a quoted name is stored as written - not folded to upper case");
        }
    }

    @Test
    void theEngineCanQueryIt() throws Exception {

        SnowflakeDatabase<ListResult<Headers>> database =
                new SnowflakeDatabase<>("hostile", NorthwindSnowflake.connection());

        Engine<Headers, ListResult<Headers>> engine =
                EngineBuilder.headers(
                                database, catalog(), () -> new SqlQueryRenderer(ZoneId.of("UTC")))
                        .build();

        ListResult<Headers> result =
                engine.executeKQL(
                        "FIND revenue u FETCH u.order_date, u.order_number, u.amount",
                        ListResult::new);

        assertEquals(
                2,
                result.getRows().size(),
                "the rendered SQL did not reach the table:\n"
                        + engine.toSql(
                                "FIND revenue u FETCH u.order_date, u.order_number, u.amount"));
    }

    private static LinkResolver catalog() {

        Table table = new Table(TABLE);
        table.setColumns(
                new ArrayList<>(
                        List.of(
                                column("Order Date", "DATE", "DATE"),
                                column("order", "TEXT", "VARCHAR"),
                                column("Amount", "DECIMAL", "DECIMAL(10,2)"))));

        Schema schema = new Schema("hostile");
        schema.setTables(new ArrayList<>(List.of(table)));
        schema.setRelations(new ArrayList<>());

        Entity entity = new Entity("revenue");
        entity.setTable(TABLE);
        entity.setAttributes(
                new ArrayList<>(
                        List.of(
                                attribute("order_date", "Order Date"),
                                attribute("order_number", "order"),
                                attribute("amount", "Amount"))));

        Model model = new Model("hostile");
        model.setEntities(new ArrayList<>(List.of(entity)));
        model.setLinks(new ArrayList<>());

        return new LinkResolver(Locale.ENGLISH, schema, model, true);
    }

    private static Column column(String name, String family, String dialectType) {
        Column c = new Column(name);
        Concept concept = new Concept();
        concept.setTypeFamily(family);
        concept.setDialectType(dialectType);
        c.setConcept(concept);
        return c;
    }

    private static Attribute attribute(String name, String column) {
        Attribute a = new Attribute(name);
        a.setColumn(column);
        return a;
    }
}
