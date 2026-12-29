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

import ai.koryki.jdbc.ResultInfo;
import ai.koryki.jdbc.RowGrain;
import java.util.List;

/**
 * The plain description of a result: header and type of every column, and no statement about what a
 * row stands for.
 */
public record Headers(List<HeaderInfo> columns) implements ResultInfo {

    /**
     * Describes the result of a query; as {@code Headers::of} the function a {@link Generator} or
     * an {@link Engine} takes.
     */
    public static Headers of(KQLTranspiler transpiler) {
        return new Headers(transpiler.infos(HeaderInfo::new));
    }

    @Override
    public RowGrain rowGrain() {
        return RowGrain.UNKNOWN;
    }
}
