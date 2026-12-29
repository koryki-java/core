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

package ai.koryki.databases.cases;

import ai.koryki.catalog.SchemaToModel;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Entry;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.iql.LinkResolver;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class GeneratedListsCatalog {

    private GeneratedListsCatalog() {}

    public record Spelling(
            String text,
            String integer,
            String sku,
            String tags,
            String nums,
            String items,
            String json) {}

    private static Concept scalar(String family, String dialectType) {
        Concept concept = new Concept();
        concept.setTypeFamily(family);
        concept.setDialectType(dialectType);
        return concept;
    }

    private static Concept array(String dialectType, Concept element) {
        Concept concept = new Concept();
        concept.setTypeFamily("ARRAY");
        concept.setDialectType(dialectType);
        Map<String, Entry> entries = new LinkedHashMap<>();
        entries.put("element", Entry.of(element));
        concept.setEntries(entries);
        return concept;
    }

    private static Column column(String name, Concept concept, boolean key) {
        Column column = new Column(name);
        column.setConcept(concept);
        column.setNullable(!key);
        return column;
    }

    public static Schema schema(Spelling spelling, Map<String, Boolean> tables) {
        Schema schema = new Schema("generated");
        for (Map.Entry<String, Boolean> shape : tables.entrySet()) {
            Table table = new Table(shape.getKey());
            table.addColumn(column("id", scalar("INTEGER", spelling.integer()), true));
            table.addColumn(
                    column("tags", array(spelling.tags(), scalar("TEXT", spelling.text())), false));
            table.addColumn(
                    column(
                            "nums",
                            array(spelling.nums(), scalar("INTEGER", spelling.integer())),
                            false));
            Concept item = new Concept();
            item.setTypeFamily("STRUCT");
            Map<String, Entry> fields = new LinkedHashMap<>();
            fields.put("sku", Entry.of(scalar("TEXT", spelling.sku())));
            fields.put("qty", Entry.of(scalar("INTEGER", spelling.integer())));
            item.setEntries(fields);
            table.addColumn(column("items", array(spelling.items(), item), false));
            if (shape.getValue()) {
                Concept doc = new Concept();
                doc.setTypeFamily("STRUCT");
                doc.setTypeEncoding("JSON");
                doc.setDialectType(spelling.json());
                Map<String, Entry> members = new LinkedHashMap<>();
                members.put("n", Entry.of(scalar("INTEGER", spelling.integer())));
                doc.setEntries(members);
                table.addColumn(column("doc", doc, false));
            }
            table.setPrimaryKey(List.of("id"));
            schema.addTable(table);
        }
        return schema;
    }

    public static LinkResolver resolver(Spelling spelling, Map<String, Boolean> tables) {
        Schema schema = schema(spelling, tables);
        Model model = SchemaToModel.convert(schema);
        return new LinkResolver(Locale.ENGLISH, schema, model, true);
    }

    public static Map<String, Boolean> shapes(String... names) {
        Map<String, Boolean> shapes = new LinkedHashMap<>();
        for (String name : names) {
            shapes.put(name, name.contains("json"));
        }
        return shapes;
    }

    public static List<String> names(Map<String, Boolean> shapes) {
        return List.copyOf(shapes.keySet());
    }
}
