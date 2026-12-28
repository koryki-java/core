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

import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.quantity.UnitRegistry;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a schema names a unit or a quantity nobody knows.
 *
 * <p>Such a code does not stop a schema from loading, and the column is read as if it said nothing:
 * no unit in a title, no axis shared with another figure. This lists the places, for the test of a
 * catalog. The known codes are those of {@link UnitRegistry}.
 */
public final class UnitAudit {

    private UnitAudit() {}

    /**
     * @param where the column, part or concept, as {@link WordingAudit} names them: {@code
     *     ort.address/geo/lat}, {@code concept:point}
     * @param field {@code unit} or {@code quantity}
     * @param code what stands there
     */
    public record Unknown(String where, String field, String code) {}

    public static List<Unknown> audit(Schema schema) {
        List<Unknown> unknown = new ArrayList<>();
        for (Table table : schema.getTables()) {
            for (Column column : table.getColumns()) {
                walk(unknown, table.getName() + "." + column.getName(), column.getConcept());
            }
        }
        if (schema.getConcepts() != null) {
            schema.getConcepts()
                    .forEach((name, concept) -> walk(unknown, "concept:" + name, concept));
        }
        return unknown;
    }

    private static void walk(List<Unknown> unknown, String where, Concept concept) {
        if (concept == null) {
            return;
        }
        if (concept.getUnit() != null && UnitRegistry.unit(concept.getUnit()).isEmpty()) {
            unknown.add(new Unknown(where, "unit", concept.getUnit()));
        }
        if (concept.getQuantity() != null && UnitRegistry.kind(concept.getQuantity()).isEmpty()) {
            unknown.add(new Unknown(where, "quantity", concept.getQuantity()));
        }
        if (concept.getEntries() != null) {
            // a part that only names a concept is audited where that concept is
            concept.getEntries()
                    .forEach((key, entry) -> walk(unknown, where + "/" + key, entry.getConcept()));
        }
    }
}
