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

/**
 * An access path of a table: what the database keeps besides the rows to find some of them without
 * reading all.
 */
public class Index {

    private String name;
    private String method;
    private String opclass;
    private List<IndexKey> keys = new ArrayList<>();
    private String where;

    public Index() {}

    public Index(String name, String method, List<IndexKey> keys) {
        this.name = name;
        this.method = method;
        this.keys = new ArrayList<>(keys);
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getOpclass() {
        return opclass;
    }

    public void setOpclass(String opclass) {
        this.opclass = opclass;
    }

    public List<IndexKey> getKeys() {
        return keys;
    }

    public void setKeys(List<IndexKey> keys) {
        this.keys = new ArrayList<>(keys);
    }

    /**
     * The predicate of a partial index, as the database prints it; null for an index over all rows.
     * A partial index serves only queries that imply it, so nothing is rewritten for one.
     */
    public String getWhere() {
        return where;
    }

    public void setWhere(String where) {
        this.where = where;
    }
}
