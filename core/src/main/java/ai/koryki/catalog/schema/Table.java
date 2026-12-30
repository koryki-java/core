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
package ai.koryki.catalog.schema;

import java.util.ArrayList;
import java.util.List;

public class Table {

    private String name;
    private String label;
    private String comment;
    private String description;
    private List<String> qualifier;
    private List<Column> columns;
    private List<String> primaryKey;
    private List<List<String>> uniqueKeys;
    private List<BusinessKeyColumn> businessKey;
    private List<String> nameColumns;
    private List<Index> indexes;

    public Table() {
        this(null, null, null, new ArrayList<>());
    }

    public Table(String name) {
        this(name, null, null, new ArrayList<>());
    }

    public Table(String name, String comment, String description) {
        this(name, comment, description, new ArrayList<>());
    }

    public Table(String name, String comment, String description, List<Column> columns) {
        this.name = name;
        this.comment = comment;
        this.description = description;
        this.columns = new ArrayList<>(columns);
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /**
     * The parts the table is written under, outermost first ({@code [db, schema]}); null when the
     * table has none of its own and takes the schema's prefix, empty when it is written bare. Each
     * part is one exact stored name: a dot inside it is part of the name and is quoted with it.
     */
    public List<String> getQualifier() {
        return qualifier;
    }

    public void setQualifier(List<String> qualifier) {
        this.qualifier = qualifier == null ? null : new ArrayList<>(qualifier);
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<Column> getColumns() {
        return columns;
    }

    public void setColumns(List<Column> columns) {
        this.columns = new ArrayList<>(columns);
    }

    public void addColumn(Column column) {
        this.columns.add(column);
    }

    /**
     * The columns of the primary key, in key order and by their physical names; null when the
     * catalog does not say, empty when the table is known to have none.
     */
    public List<String> getPrimaryKey() {
        return primaryKey;
    }

    public void setPrimaryKey(List<String> primaryKey) {
        this.primaryKey = primaryKey == null ? null : new ArrayList<>(primaryKey);
    }

    /**
     * The other keys of the table, each a list of columns by their physical names: no two rows have
     * the same values in all of them. Null when the catalog says nothing about them.
     *
     * <p>A statement about the rows, whether the database enforces it or not: a view or a table of
     * a warehouse has keys too. It is relied on like the primary key, so a key that does not hold
     * makes a query count rows twice. A column of a key may be null; such a key then tells apart
     * only the rows without a null.
     */
    public List<List<String>> getUniqueKeys() {
        return uniqueKeys;
    }

    public void setUniqueKeys(List<List<String>> uniqueKeys) {
        if (uniqueKeys == null) {
            this.uniqueKeys = null;
            return;
        }
        this.uniqueKeys = new ArrayList<>();
        for (List<String> key : uniqueKeys) {
            this.uniqueKeys.add(key == null ? null : new ArrayList<>(key));
        }
    }

    /**
     * The columns by which people know which thing a row is about, such as a customer number beside
     * a technical primary key; null when the catalog does not say.
     *
     * <p>The whole key is a unique key and is relied on like one of {@link #getUniqueKeys}, where
     * it need not be repeated. Where a thing has several rows, one for each of its versions, at
     * least one column is {@linkplain BusinessKeyColumn#getOrdered ordered}: the others say which
     * thing it is, the ordered ones which version, the first of them counting first.
     */
    public List<BusinessKeyColumn> getBusinessKey() {
        return businessKey;
    }

    public void setBusinessKey(List<BusinessKeyColumn> businessKey) {
        this.businessKey = businessKey == null ? null : new ArrayList<>(businessKey);
    }

    /**
     * The columns that name the thing a row is about, in the order they are read, such as last name
     * and first name. Null when the catalog does not say, empty when such a thing has no name.
     *
     * <p>A name is no key: two things may share one, and a thing may have none. A name that is
     * unique is stated in {@link #getUniqueKeys} too.
     */
    public List<String> getNameColumns() {
        return nameColumns;
    }

    public void setNameColumns(List<String> nameColumns) {
        this.nameColumns = nameColumns == null ? null : new ArrayList<>(nameColumns);
    }

    /**
     * The access paths of the table, or null when the catalog says nothing about them. Null and not
     * empty on purpose: a table whose indexes are not known must not be written as one that has
     * none.
     */
    public List<Index> getIndexes() {
        return indexes;
    }

    public void setIndexes(List<Index> indexes) {
        this.indexes = indexes == null ? null : new ArrayList<>(indexes);
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }
}
