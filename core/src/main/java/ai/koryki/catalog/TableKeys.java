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
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The keys a table states: whether they hold together, and the older way to say the primary key, by
 * the position of each column. What the keys <em>mean</em> is asked of {@link Tables}.
 */
public final class TableKeys {

    private TableKeys() {}

    /**
     * The stated keys of a schema, wherever it came from: a key names columns of its table, each
     * once; a column of the primary key is not declared nullable; and where the columns give the
     * primary key too, by {@link Column#getPkPos}, it is the same one.
     */
    public static void check(Schema schema) {
        for (Table t : schema.getTables()) {
            if (t.getPrimaryKey() != null) {
                checkPrimary(t);
            }
            if (t.getUniqueKeys() != null) {
                for (List<String> key : t.getUniqueKeys()) {
                    String where = where(t) + "the unique key " + key;
                    if (key == null || key.isEmpty()) {
                        throw new KorykiaiException(where(t) + "a unique key without columns");
                    }
                    checkColumns(t, key, where);
                }
            }
        }
    }

    private static void checkPrimary(Table t) {
        List<String> key = t.getPrimaryKey();
        String where = where(t) + "the primary key " + key;
        checkColumns(t, key, where);
        for (String name : key) {
            if (Tables.column(t, name)
                    .filter(c -> Boolean.TRUE.equals(c.getNullable()))
                    .isPresent()) {
                throw new KorykiaiException(where + " has the nullable column " + name);
            }
        }
        List<String> positions = byPosition(t);
        if (!positions.isEmpty() && !positions.equals(key)) {
            throw new KorykiaiException(
                    where + " is another one than the pkPos of the columns say: " + positions);
        }
    }

    private static void checkColumns(Table t, List<String> key, String where) {
        Set<String> seen = new HashSet<>();
        for (String name : key) {
            if (name == null || Tables.column(t, name).isEmpty()) {
                throw new KorykiaiException(where + " names an unknown column: " + name);
            }
            if (!seen.add(name)) {
                throw new KorykiaiException(where + " names a column twice: " + name);
            }
        }
    }

    private static String where(Table t) {
        return "table " + Tables.text(Tables.identifier(t)) + ": ";
    }

    /**
     * Gives the columns their position where only the table says the primary key, for a reader that
     * still asks the columns.
     */
    static void fillPositions(Schema schema) {
        for (Table t : schema.getTables()) {
            if (t.getPrimaryKey() == null) {
                continue;
            }
            for (int i = 0; i < t.getPrimaryKey().size(); i++) {
                Tables.column(t, t.getPrimaryKey().get(i)).orElseThrow().setPkPos(i + 1);
            }
        }
    }

    /** The primary key as the columns say it, in key order; empty when none does. */
    @SuppressWarnings("deprecation")
    static List<String> byPosition(Table table) {
        return table.getColumns().stream()
                .filter(c -> c.getPkPos() > 0)
                .sorted(Comparator.comparingInt(Column::getPkPos))
                .map(Column::getName)
                .toList();
    }
}
