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
import ai.koryki.catalog.domain.Link;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Relation;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.catalog.schema.TableIdentifier;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Finds the entities, links, tables and relations of a catalog without searching its lists each time. They are
 * looked up thousands of times for one question, which is why this is the only way to them by name.
 *
 * <p>The catalog stays the truth, and may change: a list is read again when it is another list or has another
 * size, and when the element found no longer has the name. A name that is not found is searched for in the
 * list. Only an element that takes the place of another of the same name, the size unchanged, goes unnoticed,
 * and so does a relation whose tables are changed.
 *
 * <p>For several threads: what was read is replaced as a whole, never changed.
 */
public final class CatalogIndex {

    private final Model model;
    private final Schema schema;
    private final Keys<String, Entity> entities = new Keys<>(Entity::getName);
    private final Keys<String, Link> links = new Keys<>(Link::getName);
    private final Keys<String, Relation> relations = new Keys<>(Relation::getName);
    private final Keys<TableIdentifier, Table> tables = new Keys<>(Tables::identifier);
    private volatile Joins joins;

    private record Ends(TableIdentifier start, TableIdentifier end) {
    }

    private record Joins(List<Relation> list, int size, Map<Ends, List<Relation>> byEnds) {
    }

    public CatalogIndex(Model model, Schema schema) {
        this.model = model;
        this.schema = schema;
    }

    /** For a catalog of which only the model is at hand. */
    public CatalogIndex(Model model) {
        this(model, null);
    }

    /** For a catalog of which only the schema is at hand. */
    public CatalogIndex(Schema schema) {
        this(null, schema);
    }

    public Optional<Entity> entity(String name) {
        return entities.find(model.getEntities(), name);
    }

    public Optional<Link> link(String name) {
        return links.find(model.getLinks(), name);
    }

    public Optional<Relation> relation(String name) {
        return relations.find(schema.getRelations(), name);
    }

    public Optional<Table> table(TableIdentifier identifier) {
        return tables.find(schema.getTables(), identifier);
    }

    /** The table of this name that has no qualifier of its own. */
    public Optional<Table> table(String name) {
        return table(Tables.identifier(null, name));
    }

    /**
     * The relations from one table to another, in the order of the schema.
     *
     * @param foreignKey the name of the only one wanted, or null for all
     */
    public List<Relation> relations(TableIdentifier start, TableIdentifier end, String foreignKey) {
        List<Relation> list = schema.getRelations();
        Joins current = joins;
        if (current == null || current.list() != list || current.size() != list.size()) {
            current = new Joins(list, list.size(), list.stream().collect(Collectors.groupingBy(
                    r -> new Ends(Tables.startIdentifier(r), Tables.endIdentifier(r)))));
            joins = current;
        }
        List<Relation> between = current.byEnds().getOrDefault(new Ends(start, end), List.of());
        return foreignKey == null
                ? Collections.unmodifiableList(between)
                : between.stream().filter(r -> r.getName().equals(foreignKey)).toList();
    }

    private static final class Keys<K, T> {

        private final Function<T, K> key;
        private volatile Read<K, T> read;

        private record Read<K, T>(List<T> list, int size, Map<K, T> byKey) {
        }

        private Keys(Function<T, K> key) {
            this.key = key;
        }

        /** The first element of that key. */
        private Optional<T> find(List<T> list, K wanted) {
            Read<K, T> current = read;
            if (current == null || current.list() != list || current.size() != list.size()) {
                current = read(list);
            }
            T found = current.byKey().get(wanted);
            if (found != null && key.apply(found).equals(wanted)) {
                return Optional.of(found);
            }
            Optional<T> searched = list.stream().filter(e -> key.apply(e).equals(wanted)).findFirst();
            if (found != null || searched.isPresent()) {
                read(list); // a name has changed
            }
            return searched;
        }

        private Read<K, T> read(List<T> list) {
            Map<K, T> byKey = new HashMap<>();
            for (T element : list) {
                byKey.putIfAbsent(key.apply(element), element);
            }
            Read<K, T> current = new Read<>(list, list.size(), byKey);
            read = current;
            return current;
        }
    }
}
