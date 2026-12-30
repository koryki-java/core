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
import ai.koryki.catalog.schema.BusinessKeyColumn;
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Concept;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.catalog.types.CoreTypeFamily;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class TableKeys {

    private TableKeys() {}

    /**
     * The stated keys of a schema, wherever it came from: a key names columns of its table, each
     * once; and a column of the primary key is not declared nullable. For the business key see
     * {@link #checkBusiness}.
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
            if (t.getNameColumns() != null && !t.getNameColumns().isEmpty()) {
                List<String> name = t.getNameColumns();
                checkColumns(t, name, where(t) + "nameColumns " + name);
            }
            if (t.getBusinessKey() != null) {
                checkBusiness(schema, t);
            }
        }
    }

    /**
     * A column of the key says which thing it is, and an ordered one can order: it is no text,
     * where "10" stands before "9", and what a missing value means is said where one is possible.
     */
    private static void checkBusiness(Schema schema, Table t) {
        List<String> key =
                t.getBusinessKey().stream().map(k -> k == null ? null : k.getColumn()).toList();
        String where = where(t) + "the business key " + key;
        checkColumns(t, key, where);
        if (Tables.thingKey(t).isEmpty()) {
            throw new KorykiaiException(
                    where
                            + " needs a column that is not ordered: it says which thing a row is about");
        }
        for (BusinessKeyColumn k : t.getBusinessKey()) {
            Column column = Tables.column(t, k.getColumn()).orElseThrow();
            if (!k.ordered()) {
                if (k.getNulls() != null) {
                    throw new KorykiaiException(
                            where
                                    + " says nulls for "
                                    + k.getColumn()
                                    + ", which is not ordered: only an order has a first and a last");
                }
                continue;
            }
            if (isText(schema, column)) {
                throw new KorykiaiException(
                        where
                                + " is ordered by the text "
                                + k.getColumn()
                                + ": a text puts '10' before '9', use a number or a time");
            }
            if (k.getNulls() == null && Boolean.TRUE.equals(column.getNullable())) {
                throw new KorykiaiException(
                        where
                                + " is ordered by the nullable column "
                                + k.getColumn()
                                + ": say \"nulls\": \"first\" (without a value it is the oldest version)"
                                + " or \"last\" (the newest), or \"nullable\": false if it always has"
                                + " a value");
            }
        }
    }

    private static boolean isText(Schema schema, Column column) {
        Concept concept = column.getConcept();
        if (column.getConceptRef() != null && schema.getConcepts() != null) {
            concept = schema.getConcepts().get(column.getConceptRef());
        }
        return concept != null && CoreTypeFamily.TEXT.name().equals(concept.getTypeFamily());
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
}
