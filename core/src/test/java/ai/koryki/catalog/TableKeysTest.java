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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The keys a table states in a {@code db.json}: read, checked, written and copied. */
@SuppressWarnings("deprecation")
class TableKeysTest {

    private static final String PLAIN = "{\"name\":\"a\"},{\"name\":\"b\"},{\"name\":\"c\"}";
    private static final String KEYS =
            "\"primaryKey\":[\"b\",\"a\"],\"uniqueKeys\":[[\"c\"],[\"a\",\"c\"]],";

    private static Schema read(String keys, String columns) {
        return CatalogLoader.readSchemaJson(
                "{\"name\":\"d\",\"tables\":[{"
                        + keys
                        + "\"name\":\"t\",\"columns\":["
                        + columns
                        + "]}]}");
    }

    private static Table table(Schema schema) {
        return Tables.find(schema, "t").orElseThrow();
    }

    private static void refused(String keys, String columns, String reason) {
        KorykiaiException e = assertThrows(KorykiaiException.class, () -> read(keys, columns));
        assertTrue(e.getMessage().contains(reason), e.getMessage());
    }

    @Test
    void theKeysAreReadAndTheColumnsGetTheirPosition() {
        Table t = table(read(KEYS, PLAIN));
        assertEquals(List.of("b", "a"), Tables.primaryKey(t));
        assertEquals(List.of(List.of("c"), List.of("a", "c")), t.getUniqueKeys());
        assertEquals(List.of(2, 1, 0), t.getColumns().stream().map(c -> c.getPkPos()).toList());
    }

    @Test
    void aCatalogWithPositionsIsReadAsBefore() {
        Table t = table(read("", "{\"name\":\"a\",\"pkPos\":2},{\"name\":\"b\",\"pkPos\":1}"));
        assertNull(t.getPrimaryKey());
        assertEquals(List.of("b", "a"), Tables.primaryKey(t));
    }

    @Test
    void bothFormsMayStandTogetherIfTheyAgree() {
        String columns = "{\"name\":\"a\",\"pkPos\":2},{\"name\":\"b\",\"pkPos\":1}";
        assertEquals(
                List.of("b", "a"),
                Tables.primaryKey(table(read("\"primaryKey\":[\"b\",\"a\"],", columns))));
        refused("\"primaryKey\":[\"a\",\"b\"],", columns, "pkPos");
        refused("\"primaryKey\":[],", columns, "pkPos");
    }

    @Test
    void aKeyThatCannotBeOneIsRefused() {
        refused("\"primaryKey\":[\"x\"],", PLAIN, "unknown column: x");
        refused("\"uniqueKeys\":[[\"a\",\"x\"]],", PLAIN, "unknown column: x");
        refused("\"uniqueKeys\":[[\"a\",\"a\"]],", PLAIN, "twice: a");
        refused("\"uniqueKeys\":[[]],", PLAIN, "without columns");
        refused(
                "\"primaryKey\":[\"a\"],",
                "{\"name\":\"a\",\"nullable\":true}",
                "nullable column a");
    }

    @Test
    void theKeysSurviveAWriteAndACopy(@TempDir Path dir) throws IOException {
        File out = dir.resolve("db.json").toFile();
        Util.write(SchemaCopy.deepCopy(read(KEYS, PLAIN)), out);

        Table t = table(CatalogLoader.readSchemaJson(Files.readString(out.toPath())));
        assertEquals(List.of("b", "a"), t.getPrimaryKey());
        assertEquals(List.of(List.of("c"), List.of("a", "c")), t.getUniqueKeys());
    }

    @Test
    void aTableThatStatesNoKeysIsWrittenWithoutThem(@TempDir Path dir) throws IOException {
        File out = dir.resolve("db.json").toFile();
        Util.write(read("", PLAIN), out);
        String json = Files.readString(out.toPath());
        assertFalse(json.contains("primaryKey") || json.contains("uniqueKeys"), json);
    }
}
