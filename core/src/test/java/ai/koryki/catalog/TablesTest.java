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
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Index;
import ai.koryki.catalog.schema.IndexKey;
import ai.koryki.catalog.schema.Table;
import java.util.List;
import org.junit.jupiter.api.Test;

/** When columns pin down at most one row: the primary key, or a unique key. */
class TablesTest {

    private static Table table(String... pk) {
        Table t = new Table("t");
        for (String name : List.of("id", "a", "b", "doc")) {
            Column c = new Column();
            c.setName(name);
            t.getColumns().add(c);
        }
        t.setPrimaryKey(pk.length == 0 ? null : List.of(pk));
        return t;
    }

    @Test
    void thePrimaryKeyIsAKey() {
        Table t = table("id");
        assertTrue(Tables.isKey(t, List.of("id")));
        assertTrue(Tables.isKey(t, List.of("ID", "a")), "more columns than the key, and no case");
        assertFalse(Tables.isKey(t, List.of("a")));
    }

    @Test
    void aCompositeKeyNeedsAllItsColumns() {
        Table t = table("id", "a");
        assertFalse(Tables.isKey(t, List.of("id")));
        assertTrue(Tables.isKey(t, List.of("id", "a")));
    }

    @Test
    void aUniqueKeyIsAKey() {
        Table t = table("id");
        t.setUniqueKeys(List.of(List.of("a", "b")));
        assertTrue(Tables.isKey(t, List.of("a", "b")));
        assertFalse(Tables.isKey(t, List.of("a")), "part of a composite unique key");
    }

    @Test
    void anIndexIsNoKey() {
        Table t = table();
        t.setIndexes(List.of(new Index("i", "btree", List.of(new IndexKey("a", null, null)))));
        assertFalse(Tables.isKey(t, List.of("a")));
        assertFalse(Tables.hasKeyInformation(t), "an access path says nothing about keys");
    }

    @Test
    void whatTheCatalogDoesNotSayIsNotAKey() {
        Table none = table();
        assertFalse(Tables.isKey(none, List.of("id", "a", "b", "doc")));
        assertFalse(Tables.hasKeyInformation(none));

        Table knownToHaveNone = table();
        knownToHaveNone.setPrimaryKey(List.of());
        assertFalse(Tables.isKey(knownToHaveNone, List.of("id")));
        assertTrue(Tables.hasKeyInformation(knownToHaveNone));

        assertTrue(Tables.hasKeyInformation(table("id")));
    }

    private static Table notNull(Table t, String... names) {
        for (String n : names) {
            t.getColumns().stream()
                    .filter(c -> c.getName().equals(n))
                    .forEach(c -> c.setNullable(false));
        }
        return t;
    }

    @Test
    void theIdentityIsThePrimaryKeyThenTheUniqueKeysOfColumnsThatAreNotNull() {
        Table t = notNull(table("id"), "a", "b");
        t.setUniqueKeys(List.of(List.of("a", "b"), List.of("b")));
        assertEquals(
                List.of(List.of("id"), List.of("b"), List.of("a", "b")), Tables.identifying(t));
    }

    @Test
    void aUniqueKeyOverANullableColumnIsNoIdentity() {
        Table t = table();
        t.setUniqueKeys(List.of(List.of("a")));
        assertEquals(List.of(), Tables.identifying(t), "NULLs are equal in a DISTINCT");
        notNull(t, "a");
        assertEquals(List.of(List.of("a")), Tables.identifying(t));
    }

    @Test
    void aKeyThatRepeatsAnEarlierOneIsLeftOut() {
        Table t = notNull(table("id"), "id");
        t.setUniqueKeys(List.of(List.of("id")));
        assertEquals(List.of(List.of("id")), Tables.identifying(t));
    }

    @Test
    void aTableThatStatesNoKeyHasNoIdentity() {
        Table t = notNull(table(), "a");
        assertEquals(List.of(), Tables.identifying(t));
    }

    @Test
    void aStatedKeyNeedsNoIndex() {
        Table t = notNull(table(), "b");
        t.setPrimaryKey(List.of("id"));
        t.setUniqueKeys(List.of(List.of("a", "doc"), List.of("b")));

        assertEquals(List.of("id"), Tables.primaryKey(t));
        assertTrue(Tables.isKey(t, List.of("ID")));
        assertTrue(Tables.isKey(t, List.of("doc", "a")));
        assertFalse(Tables.isKey(t, List.of("a")), "part of a composite unique key");
        assertEquals(List.of(List.of("id"), List.of("b")), Tables.identifying(t));
    }

    @Test
    void anEmptyStatementIsKeyInformationToo() {
        Table noPrimary = table();
        noPrimary.setPrimaryKey(List.of());
        assertTrue(Tables.hasKeyInformation(noPrimary));
        assertFalse(Tables.isKey(noPrimary, List.of("id")));

        Table noUnique = table();
        noUnique.setUniqueKeys(List.of());
        assertTrue(Tables.hasKeyInformation(noUnique));
    }
}
