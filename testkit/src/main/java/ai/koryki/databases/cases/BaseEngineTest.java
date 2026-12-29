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

import ai.koryki.jdbc.ResultInfo;
import ai.koryki.kql.Engine;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class BaseEngineTest<D extends ResultInfo> {

    protected Engine<D, ListWithSqlResult<D>> engine;

    protected String db;
    protected boolean checktype;

    protected abstract String schema();

    protected String suffix() {
        return ".kql";
    }

    protected Path queriesRoot() {
        return Fixtures.queries(schema());
    }

    protected Path expectedCsv() {
        return Fixtures.expectedCsv(schema());
    }

    protected Path expectedSql() {
        return Fixtures.expectedSql(db, schema());
    }

    protected Path expectedViolations() {
        return Fixtures.expectedViolations(db, schema());
    }

    protected Path localQueries() {
        return null;
    }

    protected Path localExpectedCsv() {
        return null;
    }

    protected Path localExpectedSql() {
        return null;
    }

    protected Path localExpectedViolations() {
        return localExpectedSql() == null ? null : localExpectedSql().resolveSibling("violations");
    }

    public BaseEngineTest(String db) {
        this(db, false);
    }

    public BaseEngineTest(String db, boolean checktype) {
        this.db = db;
        this.checktype = checktype;
    }

    protected Stream<Path> testFiles() throws IOException {
        Stream<Path> shared = walk(queriesRoot());
        return localQueries() == null ? shared : Stream.concat(shared, walk(localQueries()));
    }

    private Stream<Path> walk(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return Stream.empty();
        }
        return Files.walk(root, FileVisitOption.FOLLOW_LINKS)
                .filter(p -> p.toString().endsWith(suffix()))
                // 'invalid' queries assert a validation/parse failure (see the transpiler
                // tests); they cannot execute, so the engine tests skip them.
                .filter(p -> !p.getFileName().toString().startsWith("invalid"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("testFiles")
    void testEachFile(Path kql) throws IOException {

        boolean local = localQueries() != null && kql.startsWith(localQueries());

        TestUtil.test(
                kql,
                suffix(),
                engine,
                local ? localQueries() : queriesRoot(),
                local ? localExpectedCsv() : expectedCsv(),
                local ? localExpectedSql() : expectedSql(),
                local ? localExpectedViolations() : expectedViolations(),
                db,
                checktype);
    }
}
