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
package ai.koryki.iql.query;

import java.util.List;

/**
 * The columns an explicitly written join compares, as two ordered lists of equal length: {@code
 * left.get(i)} is matched against {@code right.get(i)}.
 */
public record JoinColumns(List<String> left, List<String> right) {

    public JoinColumns {
        if (left == null || right == null) {
            throw new IllegalArgumentException("join columns: both sides are required");
        }
        if (left.size() != right.size()) {
            throw new IllegalArgumentException(
                    "join columns: "
                            + left.size()
                            + " on the left but "
                            + right.size()
                            + " on the right — every column needs its counterpart");
        }
        if (left.isEmpty()) {
            throw new IllegalArgumentException("join columns: at least one column is required");
        }
        left = List.copyOf(left);
        right = List.copyOf(right);
    }

    public static JoinColumns shared(List<String> columns) {
        return new JoinColumns(columns, columns);
    }
}
