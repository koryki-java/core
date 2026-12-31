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
import ai.koryki.catalog.schema.BusinessKeyColumn;
import ai.koryki.catalog.schema.Column;
import ai.koryki.catalog.schema.Index;
import ai.koryki.catalog.schema.Relation;
import ai.koryki.catalog.schema.Schema;
import ai.koryki.catalog.schema.Table;
import ai.koryki.catalog.schema.TableIdentifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public final class Tables {

    private Tables() {}

    /**
     * Which table this is: its own qualifier and its name. The one place it is worked out -- ask
     * here, never compare {@link Table#getName} to find a table.
     *
     * <p>The schema's {@code schemaPrefix} is not part of it: it is the same for every table and
     * tells none of them apart.
     */
    public static TableIdentifier identifier(Table table) {
        return identifier(table.getQualifier(), table.getName());
    }

    public static TableIdentifier startIdentifier(Relation relation) {
        return identifier(relation.getStartQualifier(), relation.getStartTable());
    }

    public static TableIdentifier endIdentifier(Relation relation) {
        return identifier(relation.getEndQualifier(), relation.getEndTable());
    }

    public static TableIdentifier identifier(Entity entity) {
        return identifier(
                entity.getTableQualifier(),
                entity.getTable() != null ? entity.getTable() : entity.getName());
    }

    public static TableIdentifier identifier(List<String> qualifier, String name) {
        return new TableIdentifier(qualifier == null ? List.of() : List.copyOf(qualifier), name);
    }

    public static String text(TableIdentifier identifier) {
        List<String> parts = new ArrayList<>(identifier.qualifier());
        parts.add(identifier.name());
        return String.join(".", parts);
    }

    public static Optional<Table> find(Schema schema, TableIdentifier identifier) {
        return schema.getTables().stream()
                .filter(t -> identifier(t).equals(identifier))
                .findFirst();
    }

    public static Optional<Table> find(Schema schema, String name) {
        return find(schema, identifier(null, name));
    }

    public static Optional<Column> column(Table table, String name) {
        return table.getColumns().stream().filter(c -> c.getName().equals(name)).findFirst();
    }

    public static List<Index> indexesOn(Table table, String column) {
        if (table.getIndexes() == null) {
            return List.of();
        }
        return table.getIndexes().stream()
                .filter(i -> i.getKeys().stream().anyMatch(k -> column.equals(k.getColumn())))
                .toList();
    }

    public static List<String> primaryKey(Table table) {
        return table.getPrimaryKey() == null ? List.of() : List.copyOf(table.getPrimaryKey());
    }

    /**
     * The keys of the table besides the primary key, each the list of its columns, smallest first:
     * {@link Table#getUniqueKeys} and the whole {@link Table#getBusinessKey}. Their columns may be
     * null, see {@link #identifying}.
     */
    public static List<List<String>> uniqueKeys(Table table) {
        Stream<List<String>> stated =
                table.getUniqueKeys() == null ? Stream.of() : table.getUniqueKeys().stream();
        Stream<List<String>> business =
                table.getBusinessKey() == null
                        ? Stream.of()
                        : Stream.of(
                                table.getBusinessKey().stream()
                                        .map(BusinessKeyColumn::getColumn)
                                        .toList());
        return Stream.concat(stated, business)
                .map(List::copyOf)
                .sorted(Comparator.comparingInt(List::size))
                .toList();
    }

    /**
     * The columns that name the thing a row is about, in the order they are read; empty when it has
     * no name, and when the catalog does not say ({@link Table#getNameColumns} tells them apart).
     */
    public static List<String> nameColumns(Table table) {
        return table.getNameColumns() == null ? List.of() : List.copyOf(table.getNameColumns());
    }

    /**
     * The columns that say which thing a row is about: the {@linkplain Table#getBusinessKey
     * business key} without its ordered columns. Two rows with the same values in them are two
     * versions of one thing. Empty when the catalog states no business key.
     */
    public static List<String> thingKey(Table table) {
        return table.getBusinessKey() == null
                ? List.of()
                : table.getBusinessKey().stream()
                        .filter(k -> !k.ordered())
                        .map(BusinessKeyColumn::getColumn)
                        .toList();
    }

    /**
     * What orders the versions of a thing from the oldest to the newest, the first column counting
     * first. Empty when a thing has one row, or when the catalog states no business key.
     */
    public static List<BusinessKeyColumn> versionOrder(Table table) {
        return table.getBusinessKey() == null
                ? List.of()
                : table.getBusinessKey().stream().filter(BusinessKeyColumn::ordered).toList();
    }

    /**
     * Whether a join that compares these columns, each with one value, meets at most one row of the
     * table: they contain the whole primary key, or all the columns of one of its {@link
     * #uniqueKeys}.
     *
     * <p>Answers <em>false</em> when the catalog does not say. A caller that wants the benefit of
     * the doubt asks {@link #hasKeyInformation} first. Names are compared without case.
     *
     * <p>For joins only. A unique key over nullable columns allows several rows with NULL, and none
     * of them is met by a comparison with {@code =}; for {@code GROUP BY} or {@code DISTINCT},
     * where NULLs are equal, that reasoning does not hold.
     */
    public static boolean isKey(Table table, Collection<String> columns) {
        Set<String> given = lower(columns);
        List<String> primary = primaryKey(table);
        return !primary.isEmpty() && given.containsAll(lower(primary))
                || uniqueKeys(table).stream().anyMatch(k -> given.containsAll(lower(k)));
    }

    public static boolean hasKeyInformation(Table table) {
        return table.getPrimaryKey() != null
                || table.getUniqueKeys() != null
                || table.getBusinessKey() != null;
    }

    /**
     * The keys that tell the rows of a table apart, for a caller that needs a row's identity
     * ({@code DISTINCT} of it, a count of it): the primary key first, then each of its {@link
     * #uniqueKeys} that has only columns that are declared NOT NULL, smallest first. A key that
     * repeats the columns of an earlier one is left out. Each key is the list of its column names,
     * in key order.
     *
     * <p>Not {@link #isKey}: a join never meets a NULL, but {@code GROUP BY} and {@code DISTINCT}
     * treat NULLs as equal, so a unique key over nullable columns does not identify rows here.
     *
     * <p>Empty when the catalog states no such key; a table with duplicate rows has no identity to
     * be found in a catalog.
     */
    public static List<List<String>> identifying(Table table) {
        List<List<String>> keys = new ArrayList<>();
        List<String> primary = primaryKey(table);
        if (!primary.isEmpty()) {
            keys.add(primary);
        }
        uniqueKeys(table).stream()
                .filter(columns -> allNotNull(table, columns))
                .filter(columns -> keys.stream().noneMatch(k -> sameColumns(k, columns)))
                .forEach(keys::add);
        return keys;
    }

    private static boolean allNotNull(Table table, List<String> columns) {
        return columns.stream()
                .allMatch(
                        c ->
                                table.getColumns().stream()
                                        .anyMatch(
                                                x ->
                                                        x.getName().equalsIgnoreCase(c)
                                                                && Boolean.FALSE.equals(
                                                                        x.getNullable())));
    }

    private static boolean sameColumns(List<String> a, List<String> b) {
        return lower(a).equals(lower(b));
    }

    private static Set<String> lower(Collection<String> columns) {
        Set<String> set = new HashSet<>();
        columns.forEach(c -> set.add(c.toLowerCase(Locale.ROOT)));
        return set;
    }
}
