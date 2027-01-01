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

import ai.koryki.catalog.domain.Entity;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Schema;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogIndexTest {

    @Test
    void whatIsChangedAfterALookUpIsFound() {
        Model model = new Model();
        model.setEntities(new ArrayList<>());
        Entity orders = entity("orders");
        model.getEntities().add(orders);
        CatalogIndex index = new CatalogIndex(model, new Schema());
        assertSame(orders, index.entity("orders").orElseThrow());

        Entity customers = entity("customers");
        model.getEntities().add(customers);
        assertSame(customers, index.entity("customers").orElseThrow());

        orders.setName("bestellungen");
        assertTrue(index.entity("orders").isEmpty());
        assertSame(orders, index.entity("bestellungen").orElseThrow());

        model.setEntities(new ArrayList<>());
        assertTrue(index.entity("customers").isEmpty());
        assertEquals(0, model.getEntities().size());
    }

    private static Entity entity(String name) {
        Entity entity = new Entity();
        entity.setName(name);
        return entity;
    }
}
