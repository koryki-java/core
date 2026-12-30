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
import ai.koryki.catalog.schema.BusinessKeyColumn.Nulls;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TableKeysTest {

    private static final String PLAIN = "{\"name\":\"a\"},{\"name\":\"b\"},{\"name\":\"c\"}";
    private static final String KEYS =
            "\"primaryKey\":[\"b\",\"a\"],\"uniqueKeys\":[[\"c\"],[\"a\",\"c\"]],"
                    + "\"businessKey\":[{\"column\":\"c\"},{\"column\":\"b\",\"ordered\":true,\"nulls\":\"first\"}],";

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
    void theKeysAreRead() {
        Table t = table(read(KEYS, PLAIN));
        assertEquals(List.of("b", "a"), Tables.primaryKey(t));
        assertEquals(List.of(List.of("c"), List.of("a", "c")), t.getUniqueKeys());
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
    void aBusinessKeyThatCannotBeOneIsRefused() {
        String order = "{\"column\":\"b\",\"ordered\":true}";
        refused("\"businessKey\":[{\"column\":\"x\"}],", PLAIN, "unknown column: x");
        refused(
                "\"businessKey\":[{\"column\":\"b\"}," + order + "],",
                PLAIN,
                "names a column twice: b");
        refused("\"businessKey\":[],", PLAIN, "needs a column that is not ordered");
        refused("\"businessKey\":[" + order + "],", PLAIN, "needs a column that is not ordered");
        refused(
                "\"businessKey\":[{\"column\":\"a\",\"nulls\":\"last\"}],",
                PLAIN,
                "says nulls for a, which is not ordered");
        refused(
                "\"businessKey\":[{\"column\":\"a\"}," + order + "],",
                "{\"name\":\"a\"},{\"name\":\"b\",\"concept\":{\"typeFamily\":\"TEXT\"}}",
                "is ordered by the text b");
    }

    @Test
    void theNameIsReadInItsOrderAndNamesKnownColumns() {
        Table t = table(SchemaCopy.deepCopy(read("\"nameColumns\":[\"b\",\"a\"],", PLAIN)));
        assertEquals(List.of("b", "a"), Tables.nameColumns(t));
        assertFalse(Tables.isKey(t, List.of("a", "b")), "a name is no key");

        assertEquals(List.of(), table(read("\"nameColumns\":[],", PLAIN)).getNameColumns());
        assertNull(table(read("", PLAIN)).getNameColumns());
        refused("\"nameColumns\":[\"x\"],", PLAIN, "unknown column: x");
        refused("\"nameColumns\":[\"a\",\"a\"],", PLAIN, "twice: a");
    }

    @Test
    void anOrderedColumnThatMayBeNullSaysWhatThatMeans() {
        String columns = "{\"name\":\"a\",\"nullable\":true},{\"name\":\"b\",\"nullable\":true}";
        String key = "\"businessKey\":[{\"column\":\"a\"},{\"column\":\"b\",\"ordered\":true%s}],";
        refused(key.formatted(""), columns, "ordered by the nullable column b: say \"nulls\"");

        Table t = table(read(key.formatted(",\"nulls\":\"last\""), columns));
        assertEquals(Nulls.LAST, Tables.versionOrder(t).get(0).getNulls());
        assertEquals(List.of("a"), Tables.thingKey(t), "which thing it is may be unknown");
    }

    @Test
    void theKeysSurviveAWriteAndACopy(@TempDir Path dir) throws IOException {
        File out = dir.resolve("db.json").toFile();
        Util.write(SchemaCopy.deepCopy(read(KEYS, PLAIN)), out);

        String json = Files.readString(out.toPath());
        assertTrue(json.replaceAll("\\s", "").contains("{\"column\":\"c\"}"), json);
        Table t = table(CatalogLoader.readSchemaJson(json));
        assertEquals(List.of("c"), Tables.thingKey(t));
        assertEquals("b", Tables.versionOrder(t).get(0).getColumn());
        assertEquals(Nulls.FIRST, Tables.versionOrder(t).get(0).getNulls());
        assertEquals(List.of("b", "a"), t.getPrimaryKey());
        assertEquals(List.of(List.of("c"), List.of("a", "c")), t.getUniqueKeys());
    }

    @Test
    void aTableThatStatesNoKeysIsWrittenWithoutThem(@TempDir Path dir) throws IOException {
        File out = dir.resolve("db.json").toFile();
        Util.write(read("", PLAIN), out);
        String json = Files.readString(out.toPath());
        assertFalse(json.contains("Key"), json);
    }
}
