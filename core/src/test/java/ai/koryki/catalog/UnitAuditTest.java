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

import static org.junit.jupiter.api.Assertions.assertEquals;

import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Entry;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UnitAuditTest {

    private static Concept concept(String unit, String quantity) {
        Concept concept = new Concept();
        concept.setUnit(unit);
        concept.setQuantity(quantity);
        return concept;
    }

    @Test
    void listsTheCodesNobodyKnowsAndWhereTheyStand() {
        Column good = new Column("freight");
        good.setConcept(concept("EUR", "money"));
        Column bad = new Column("weight");
        bad.setConcept(concept("stone", "heaviness"));
        Column silent = new Column("name");
        Concept point = new Concept();
        point.setEntries(Map.of("lat", Entry.of(concept("deg", null)), "kind", Entry.of("TEXT")));

        Schema schema = new Schema("s");
        schema.setTables(List.of(new Table("t", null, null, List.of(good, bad, silent))));
        schema.setConcepts(Map.of("point", point));

        assertEquals(
                List.of(
                        new UnitAudit.Unknown("t.weight", "unit", "stone"),
                        new UnitAudit.Unknown("t.weight", "quantity", "heaviness"),
                        new UnitAudit.Unknown("concept:point/lat", "unit", "deg")),
                UnitAudit.audit(schema));
    }
}
