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
package ai.koryki.snowflake.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ai.koryki.catalog.schema.Column;
import ai.koryki.jdbc.Database;
import ai.koryki.jdbc.ListResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class SchemaExportTest {

    @Test
    void nullableIsReadFromYesAndNo() throws Exception {
        Database<ListResult<?>> information =
                new Database<>() {
                    @Override
                    public void close() {}

                    @Override
                    public void executeInto(String sql, ListResult<?> result) {
                        if (sql.contains("information_schema.tables")) {
                            result.append(List.of("T", "a table"));
                        } else {
                            result.append(List.of("A", "", "NUMBER", "NO", 1));
                            result.append(List.of("B", "", "TEXT", "YES", 2));
                        }
                    }
                };

        List<Column> columns =
                new SchemaExport(information).readSchema("S").getTables().get(0).getColumns();

        assertEquals(List.of(false, true), columns.stream().map(Column::getNullable).toList());
    }
}
