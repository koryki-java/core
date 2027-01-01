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

import ai.koryki.catalog.domain.Attribute;
import ai.koryki.catalog.domain.Entity;
import ai.koryki.catalog.domain.Link;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Relation;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.catalog.schema.TableIdentifier;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Finds the entities, attributes, links, tables, columns and relations of a catalog without
 * searching its lists each time. They are looked up thousands of times for one question, which is
 * why this is the only way to them by name.
 *
 * <p>The catalog stays the truth, and may change: a list is read again when it is another list or
 * has another size, and when the element found no longer has the name. A name that is not found is
 * searched for in the list. Only an element that takes the place of another of the same name, the
 * size unchanged, goes unnoticed, and so does a relation whose tables are changed.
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

    // the lists inside an entity or a table, by its name
    private final Map<String, Keys<String, Attribute>> attributes = new ConcurrentHashMap<>();
    private final Map<String, Keys<String, Attribute>> named = new ConcurrentHashMap<>();
    private final Map<String, Keys<String, Attribute>> written = new ConcurrentHashMap<>();
    private final Map<TableIdentifier, Keys<String, Column>> columns = new ConcurrentHashMap<>();

    private record Ends(TableIdentifier start, TableIdentifier end) {}

    private record Joins(List<Relation> list, int size, Map<Ends, List<Relation>> byEnds) {}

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
     * The first attribute of the entity that has this name or stands on the column of this name.
     */
    public Optional<Attribute> attribute(Entity entity, String name) {
        return attributes
                .computeIfAbsent(
                        entity.getName(), n -> new Keys<>(Attribute::getName, Attribute::getColumn))
                .find(entity.getAttributes(), name);
    }

    /** The attribute of the entity that has this name. */
    public Optional<Attribute> attributeNamed(Entity entity, String name) {
        return named.computeIfAbsent(entity.getName(), n -> new Keys<>(Attribute::getName))
                .find(entity.getAttributes(), name);
    }

    /**
     * The attribute that is written into the database as this column: its column, or else its name.
     */
    public Optional<Attribute> attributeOfColumn(Entity entity, String column) {
        return written.computeIfAbsent(
                        entity.getName(),
                        n -> new Keys<>(a -> a.getColumn() != null ? a.getColumn() : a.getName()))
                .find(entity.getAttributes(), column);
    }

    public Optional<Column> column(Table table, String name) {
        return columns.computeIfAbsent(Tables.identifier(table), n -> new Keys<>(Column::getName))
                .find(table.getColumns(), name);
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
            current =
                    new Joins(
                            list,
                            list.size(),
                            list.stream()
                                    .collect(
                                            Collectors.groupingBy(
                                                    r ->
                                                            new Ends(
                                                                    Tables.startIdentifier(r),
                                                                    Tables.endIdentifier(r)))));
            joins = current;
        }
        List<Relation> between = current.byEnds().getOrDefault(new Ends(start, end), List.of());
        return foreignKey == null
                ? Collections.unmodifiableList(between)
                : between.stream().filter(r -> r.getName().equals(foreignKey)).toList();
    }

    private static final class Keys<K, T> {

        private final Function<T, K> key;
        private final Function<T, K> other;
        private volatile Read<K, T> read;

        private record Read<K, T>(List<T> list, int size, Map<K, T> byKey) {}

        private Keys(Function<T, K> key) {
            this(key, element -> null);
        }

        /** Elements known by two names; {@code other} may give none. */
        private Keys(Function<T, K> key, Function<T, K> other) {
            this.key = key;
            this.other = other;
        }

        private boolean is(T element, K wanted) {
            return wanted != null
                    && (wanted.equals(key.apply(element)) || wanted.equals(other.apply(element)));
        }

        /** The first element of that key. */
        private Optional<T> find(List<T> list, K wanted) {
            Read<K, T> current = read;
            if (current == null || current.list() != list || current.size() != list.size()) {
                current = read(list);
            }
            T found = current.byKey().get(wanted);
            if (found != null && is(found, wanted)) {
                return Optional.of(found);
            }
            Optional<T> searched = list.stream().filter(e -> is(e, wanted)).findFirst();
            if (found != null || searched.isPresent()) {
                read(list); // a name has changed
            }
            return searched;
        }

        private Read<K, T> read(List<T> list) {
            Map<K, T> byKey = new HashMap<>();
            for (T element : list) {
                byKey.putIfAbsent(key.apply(element), element);
                K second = other.apply(element);
                if (second != null) {
                    byKey.putIfAbsent(second, element);
                }
            }
            Read<K, T> current = new Read<>(list, list.size(), byKey);
            read = current;
            return current;
        }
    }
}
