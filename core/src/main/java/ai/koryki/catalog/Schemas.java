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
package ai.koryki.catalog;

import ai.koryki.catalog.schema.Relation;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.TableIdentifier;
import java.util.List;

/** What can be asked of a {@link Schema}. */
public final class Schemas {

    private Schemas() {}

    /** The relations from one table to another, by name of the foreign key when it is given. */
    public static List<Relation> linkRelations(
            Schema schema,
            TableIdentifier startTable,
            TableIdentifier endTable,
            String foreignKey) {
        return schema.getRelations().stream()
                .filter(
                        r ->
                                Tables.startIdentifier(r).equals(startTable)
                                        && Tables.endIdentifier(r).equals(endTable)
                                        && (foreignKey == null || r.getName().equals(foreignKey)))
                .toList();
    }

    public static List<Relation> linkRelations(
            Schema schema, TableIdentifier startTable, TableIdentifier endTable) {
        return linkRelations(schema, startTable, endTable, null);
    }
}
