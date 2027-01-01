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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Finds entities, links and relations by name without searching their lists each time. The names of a
 * catalog are looked up thousands of times for one question.
 *
 * <p>The catalog stays the truth, and may change: a list is read again when it is another list or has another
 * size, and when the element found no longer has the name. A name that is not found is searched for in the
 * list. Only an element that takes the place of another of the same name, the size unchanged, goes unnoticed.
 *
 * <p>For several threads: what was read is replaced as a whole, never changed.
 */
public final class CatalogIndex {

    private final Model model;
    private final Schema schema;
    private final Names<Entity> entities = new Names<>(Entity::getName);
    private final Names<Link> links = new Names<>(Link::getName);
    private final Names<Relation> relations = new Names<>(Relation::getName);

    public CatalogIndex(Model model, Schema schema) {
        this.model = model;
        this.schema = schema;
    }

    /** As {@link Model#getEntity}. */
    public Optional<Entity> entity(String name) {
        return entities.find(model.getEntities(), name);
    }

    /** As {@link Model#getLink}. */
    public Optional<Link> link(String name) {
        return links.find(model.getLinks(), name);
    }

    /** As {@link Schema#getRelation}. */
    public Optional<Relation> relation(String name) {
        return relations.find(schema.getRelations(), name);
    }

    private static final class Names<T> {

        private final Function<T, String> name;
        private volatile Read<T> read;

        private record Read<T>(List<T> list, int size, Map<String, T> byName) {
        }

        private Names(Function<T, String> name) {
            this.name = name;
        }

        /** The first element of that name. */
        private Optional<T> find(List<T> list, String wanted) {
            Read<T> current = read;
            if (current == null || current.list() != list || current.size() != list.size()) {
                current = read(list);
            }
            T found = current.byName().get(wanted);
            if (found != null && name.apply(found).equals(wanted)) {
                return Optional.of(found);
            }
            Optional<T> searched = list.stream().filter(e -> name.apply(e).equals(wanted)).findFirst();
            if (found != null || searched.isPresent()) {
                read(list); // a name has changed
            }
            return searched;
        }

        private Read<T> read(List<T> list) {
            Map<String, T> byName = new HashMap<>();
            for (T element : list) {
                byName.putIfAbsent(name.apply(element), element);
            }
            Read<T> current = new Read<>(list, list.size(), byName);
            read = current;
            return current;
        }
    }
}
