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

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.catalog.schema.TableIdentifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Where a table is written: the names in front of it. They live here and not on {@link Table},
 * which is plain data.
 */
public final class TableNames {

    private TableNames() {}

    /**
     * The names in front of the table, outermost first: its own qualifier, an empty one meaning
     * none; without one the schema's prefix, which is one name; without that, none.
     */
    public static List<String> qualifier(Schema schema, Table table) {
        if (table.getQualifier() != null) {
            return List.copyOf(table.getQualifier());
        }
        String prefix = schema.getSchemaPrefix();
        return prefix == null || prefix.isBlank() ? List.of() : List.of(prefix);
    }

    /**
     * The tables of a schema, wherever it came from: no two have the same {@link
     * Tables#identifier}, and a part of a qualifier is a name. A part is not parsed -- a dot in it
     * is part of the name and is quoted with it.
     */
    public static void check(Schema schema) {
        Set<TableIdentifier> identities = new HashSet<>();
        for (Table t : schema.getTables()) {
            if (!identities.add(Tables.identifier(t))) {
                throw new KorykiaiException(
                        "table "
                                + Tables.text(Tables.identifier(t))
                                + " is in the catalog twice -- two tables of one name need"
                                + " qualifiers that differ");
            }
            if (t.getQualifier() == null) {
                continue;
            }
            for (String part : t.getQualifier()) {
                if (part == null || part.isBlank()) {
                    throw new KorykiaiException(
                            "table " + t.getName() + ": a blank part in the qualifier");
                }
            }
        }
    }
}
