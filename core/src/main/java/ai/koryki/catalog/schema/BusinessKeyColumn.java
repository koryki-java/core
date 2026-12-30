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

import com.fasterxml.jackson.annotation.JsonProperty;

/** One column of {@link Table#getBusinessKey}. */
public class BusinessKeyColumn {

    /** Where a version without a value stands among the versions, from the oldest to the newest. */
    public enum Nulls {
        @JsonProperty("first")
        FIRST,
        @JsonProperty("last")
        LAST
    }

    private String column;
    private Boolean ordered;
    private Nulls nulls;

    public BusinessKeyColumn() {}

    public BusinessKeyColumn(String column) {
        this(column, null, null);
    }

    public BusinessKeyColumn(String column, Boolean ordered, Nulls nulls) {
        this.column = column;
        this.ordered = ordered;
        this.nulls = nulls;
    }

    /** The physical name of the column. */
    public String getColumn() {
        return column;
    }

    public void setColumn(String column) {
        this.column = column;
    }

    /**
     * True when the column orders the versions of one thing, the newest with the highest value, and
     * does not tell which thing it is. Said and never guessed from the type: the line number of an
     * order counts up too, and line 3 is no newer version of line 2.
     */
    public Boolean getOrdered() {
        return ordered;
    }

    public void setOrdered(Boolean ordered) {
        this.ordered = ordered;
    }

    /**
     * What an ordered column without a value means: {@code first} is the oldest version (valid from
     * ever), {@code last} the newest (still valid). Null when the column always has a value.
     */
    public Nulls getNulls() {
        return nulls;
    }

    public void setNulls(Nulls nulls) {
        this.nulls = nulls;
    }

    /** {@link #getOrdered}, false where it is not said. */
    public boolean ordered() {
        return Boolean.TRUE.equals(ordered);
    }
}
