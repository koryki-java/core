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

import java.util.List;

/**
 * Which table of a catalog is meant: the names in front of it and its own name. Plain data; the
 * ways to make and compare one are in {@code ai.koryki.catalog.Tables}.
 *
 * <p>The qualifier is the table's <em>own</em>: the parts it is written under, outermost first
 * ({@code [db, schema]}). It is empty, never null, for a table that has none -- one that takes the
 * schema's {@code schemaPrefix} or is written bare. Two identifiers are the same table when both
 * parts are equal; no string is built from them to compare.
 *
 * @param qualifier the parts in front of the name, empty for none
 * @param name the table's own name, unqualified
 */
public record TableIdentifier(List<String> qualifier, String name) {}
