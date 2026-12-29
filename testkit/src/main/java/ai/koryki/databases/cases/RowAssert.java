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
package ai.koryki.databases.cases;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ai.koryki.catalog.Util;
import ai.koryki.jdbc.ListResult;
import ai.koryki.jdbc.ResultInfo;
import ai.koryki.kql.Engine;
import ai.koryki.kql.Headers;
import java.io.File;
import java.sql.SQLException;

public class RowAssert implements TestCase {
    private int rows;
    private String kql;
    private final Engine<ResultInfo, ListResult<ResultInfo>> engine;
    private String name;

    public RowAssert(Engine<ResultInfo, ListResult<ResultInfo>> engine, String kql, int rows)
            throws SQLException {
        this(engine, kql, rows, null);
    }

    public RowAssert(
            Engine<ResultInfo, ListResult<ResultInfo>> engine, String kql, int rows, String name)
            throws SQLException {
        // An engine is immutable: rather than reconfiguring the one passed in, a second one is
        // built here that differs only in how it describes a result.
        this.engine = engine.withInfo(Headers::of);
        this.kql = kql;
        this.rows = rows;
        this.name = name;

        run();
    }

    @Override
    public void run() throws SQLException {
        ListResult<ResultInfo> result = engine.executeKQL(kql, ListResult::new);
        if (name != null) {
            Util.text(result.toCSV(), new File("build/" + name + ".csv"));
        }
        assertEquals(rows, result.getRows().size());
    }
}
