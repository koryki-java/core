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
import ai.koryki.catalog.domain.Member;
import ai.koryki.catalog.domain.Model;
import ai.koryki.catalog.domain.Notion;
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Where a model has not said in its own words what the schema says. */
public final class WordingAudit {

    private WordingAudit() {}

    public enum Kind {
        MISSING,
        UNCHANGED
    }

    public record Gap(String where, String field, Kind kind) {}

    public static List<Gap> audit(Schema schema, Model model) {
        List<Gap> gaps = new ArrayList<>();
        for (Table table : schema.getTables()) {
            Entity entity =
                    model.getEntities().stream()
                            .filter(e -> Tables.identifier(e).equals(Tables.identifier(table)))
                            .findFirst()
                            .orElse(null);
            for (Column column : table.getColumns()) {
                Concept concept =
                        column.getConcept() != null
                                ? column.getConcept()
                                : column.getConceptRef() == null || schema.getConcepts() == null
                                        ? null
                                        : schema.getConcepts().get(column.getConceptRef());
                if (concept == null || entity == null) {
                    continue;
                }
                Attribute attribute =
                        entity.getAttributes().stream()
                                .filter(
                                        a ->
                                                column.getName()
                                                        .equals(
                                                                a.getColumn() != null
                                                                        ? a.getColumn()
                                                                        : a.getName()))
                                .findFirst()
                                .orElse(null);
                if (attribute == null) {
                    continue;
                }
                String where = table.getName() + "." + column.getName();
                compare(
                        gaps,
                        where,
                        concept,
                        attribute.getLabel(),
                        attribute.getComment(),
                        attribute.getDescription());
                // The parts of a shared concept are worded by its notion, unless the attribute
                // has members of its own: those replace the notion's as a whole, so they have to
                // say every part themselves.
                if (column.getConcept() != null || attribute.getMembers() != null) {
                    walk(gaps, where, concept, attribute.getMembers());
                }
            }
        }
        if (schema.getConcepts() != null) {
            for (Map.Entry<String, Concept> shared : schema.getConcepts().entrySet()) {
                Notion notion =
                        model.getNotions() == null ? null : model.getNotions().get(shared.getKey());
                String where = "concept:" + shared.getKey();
                compare(
                        gaps,
                        where,
                        shared.getValue(),
                        notion == null ? null : notion.getLabel(),
                        notion == null ? null : notion.getComment(),
                        notion == null ? null : notion.getDescription());
                walk(gaps, where, shared.getValue(), notion == null ? null : notion.getMembers());
            }
        }
        return gaps;
    }

    private static void walk(
            List<Gap> gaps, String where, Concept concept, Map<String, Member> members) {
        if (concept.getEntries() == null) {
            return;
        }
        concept.getEntries()
                .forEach(
                        (key, entry) -> {
                            if (!entry.isInline()) {
                                return;
                            }
                            Member member = members == null ? null : members.get(key);
                            String path = where + "/" + key;
                            compare(
                                    gaps,
                                    path,
                                    entry.getConcept(),
                                    member == null ? null : member.getLabel(),
                                    member == null ? null : member.getComment(),
                                    member == null ? null : member.getDescription());
                            walk(
                                    gaps,
                                    path,
                                    entry.getConcept(),
                                    member == null ? null : member.getMembers());
                        });
    }

    private static void compare(
            List<Gap> gaps,
            String where,
            Concept said,
            String label,
            String comment,
            String description) {
        compare(gaps, where, "label", said.getLabel(), label);
        compare(gaps, where, "comment", said.getComment(), comment);
        compare(gaps, where, "description", said.getDescription(), description);
    }

    private static void compare(
            List<Gap> gaps, String where, String field, String schema, String model) {
        if (schema == null || schema.isBlank()) {
            return;
        }
        if (model == null || model.isBlank()) {
            gaps.add(new Gap(where, field, Kind.MISSING));
        } else if (Objects.equals(schema, model)) {
            gaps.add(new Gap(where, field, Kind.UNCHANGED));
        }
    }
}
