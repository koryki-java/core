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
package ai.koryki.iql.typing;

import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Entry;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.types.CoreTypeFamily;
import ai.koryki.catalog.types.TypeDescriptor;
import ai.koryki.catalog.types.TypeDescriptorParser;
import ai.koryki.catalog.types.TypeSyntax;
import ai.koryki.iql.query.Selector;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the catalog knows about the part of a nested column a selector chain ends at, read from the
 * concepts. {@code t.address@geo@lat} is the concept the {@code lat} entry of the {@code geo} entry
 * of the concept of {@code address} refers to, and a consumer that explains a result column (a
 * heading, a unit) reads its label, unit, quantity and presentation there.
 */
public final class ConceptNodes {

    private final Schema schema;

    public ConceptNodes(Schema schema) {
        this.schema = schema;
    }

    public Optional<Concept> node(Column column, List<Selector> steps) {
        if (column.getConcept() != null) {
            return node(column.getConcept(), steps);
        }
        if (column.getConceptRef() == null || schema.getConcepts() == null) {
            return Optional.empty();
        }
        return node(schema.getConcepts().get(column.getConceptRef()), steps);
    }

    public Optional<Concept> node(Concept from, List<Selector> steps) {
        Concept node = from;
        for (Selector step : steps) {
            if (node == null) {
                return Optional.empty();
            }
            node = step(node, step);
        }
        return Optional.ofNullable(node);
    }

    public Optional<Concept> element(Concept list) {
        return entry(list, "element");
    }

    public List<Concept> fields(Concept struct) {
        List<Concept> found = new ArrayList<>();
        if (CoreTypeFamily.STRUCT.is(struct.getTypeFamily()) && struct.getEntries() != null) {
            struct.getEntries().values().forEach(entry -> found.add(resolve(entry)));
        }
        return found;
    }

    private Concept step(Concept node, Selector step) {
        if (step.getFrom() != null || step.getTo() != null) {
            return null;
        }
        boolean json = "JSON".equals(node.getTypeEncoding());
        boolean named = step.getId() != null || step.getName() != null;
        String name = step.key();
        if (CoreTypeFamily.STRUCT.is(node.getTypeFamily())) {
            return json && !named ? null : field(node, step, named, name);
        } else if (CoreTypeFamily.ARRAY.is(node.getTypeFamily())) {
            return json && named ? null : entry(node, "element").orElse(null);
        } else if (CoreTypeFamily.MAP.is(node.getTypeFamily())) {
            return json && !named && !integerKeys(node) ? null : entry(node, "value").orElse(null);
        }
        return null;
    }

    private boolean integerKeys(Concept map) {
        Entry key = map.getEntries() == null ? null : map.getEntries().get("key");
        if (key == null) {
            return false;
        }
        Concept concept = resolve(key);
        if (concept.getTypeFamily() != null) {
            return "INTEGER".equals(concept.getTypeFamily());
        }
        try {
            return CoreTypeFamily.INTEGER.equals(
                    new TypeDescriptorParser() {}.inferFamily(
                            concept.getDialectType().toUpperCase()));
        } catch (IllegalArgumentException unknown) {
            return false;
        }
    }

    private Concept field(Concept struct, Selector step, boolean named, String name) {
        Map<String, Entry> entries = struct.getEntries();
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<>(entries.keySet());
        if (!named) {
            if (step.getIndex() == null) {
                return null;
            }
            int index = step.getIndex() > 0 ? step.getIndex() - 1 : names.size() + step.getIndex();
            return index >= 0 && index < names.size()
                    ? resolve(entries.get(names.get(index)))
                    : null;
        }
        for (String field : names) {
            if (field.equals(name)) {
                return resolve(entries.get(field));
            }
        }
        for (String field : names) {
            if (field.equalsIgnoreCase(name)) {
                return resolve(entries.get(field));
            }
        }
        return null;
    }

    private Optional<Concept> entry(Concept concept, String key) {
        if (concept.getEntries() == null || !concept.getEntries().containsKey(key)) {
            return Optional.empty();
        }
        return Optional.of(resolve(concept.getEntries().get(key)));
    }

    private Concept resolve(Entry entry) {
        return entry.isInline() ? entry.getConcept() : resolve(entry.getReference());
    }

    private Concept resolve(String value) {
        Concept concept = schema.getConcepts() == null ? null : schema.getConcepts().get(value);
        if (concept != null) {
            return concept;
        }
        Concept spelled = new Concept();
        spelled.setDialectType(value);
        try {
            TypeDescriptor type = TypeSyntax.parse(value, new TypeDescriptorParser() {}::parseLeaf);
            if (!type.isComplex()) {
                spelled.setTypeFamily(type.getTypeFamily().name());
            }
        } catch (IllegalArgumentException unreadable) {
            // a spelling this parser does not know says nothing more
        }
        return spelled;
    }
}
