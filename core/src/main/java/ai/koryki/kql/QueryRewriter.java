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
package ai.koryki.kql;

import ai.koryki.antlr.Range;

/** Turns a query that uses an extension of KQL into plain KQL, before the transpiler reads it. */
@FunctionalInterface
public interface QueryRewriter {

    QueryRewriter NONE = kql -> Rewrite.unchanged(kql);

    /**
     * @param kql the query as the user wrote it
     * @throws ai.koryki.iql.validate.ValidateException when the query is refused; the violations
     *     carry ranges in {@code kql} itself, not in anything rewritten
     */
    Rewrite rewrite(String kql);

    @FunctionalInterface
    interface RangeMap {
        Range toOriginal(Range range);
    }

    /**
     * @param kql the plain KQL to transpile
     * @param map where its parts come from in the original; {@code null} when nothing was rewritten
     */
    record Rewrite(String kql, RangeMap map) {

        public static Rewrite unchanged(String kql) {
            return new Rewrite(kql, null);
        }

        public boolean changed() {
            return map != null;
        }
    }
}
