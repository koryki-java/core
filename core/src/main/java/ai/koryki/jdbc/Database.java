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
package ai.koryki.jdbc;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Where SQL is executed and where its rows come from. */
public interface Database<C extends ResultConsumer<?>> extends AutoCloseable {

    @Override
    void close() throws SQLException;

    /**
     * The model zone this database was opened for (docs/TEMPORAL.md), or {@code null} if it has
     * none. A {@link JdbcDatabase} pins its session to it; {@code EngineBuilder} checks that the
     * renderer was built for the same zone, because the two are independent constructor arguments
     * and nothing else ties them together.
     */
    default java.time.ZoneId getModelZone() {
        return null;
    }

    /**
     * Runs {@code sql} and hands every row to {@code processor}. The one method a database that is
     * not JDBC has to implement, and the one the engine calls.
     */
    default void executeInto(String sql, C processor) {

        execute(sql, s -> execute(s, processor));
    }

    default C execute(String sql, Supplier<C> processor) {

        try (C p = processor.get()) {
            executeInto(sql, p);
            return p;
        }
    }

    /**
     * Whether two threads may be inside {@link #executeInto} at the same time, each with a
     * processor of its own.
     */
    default boolean allowsConcurrentExecution() {
        return false;
    }

    /**
     * JDBC only: prepares {@code sql} and hands the statement to {@code consumer}, then closes it.
     */
    default void execute(String sql, Consumer<PreparedStatement> consumer) {
        throw notJdbc();
    }

    default void execute(PreparedStatement statement, C processor) {
        throw notJdbc();
    }

    private UnsupportedOperationException notJdbc() {
        return new UnsupportedOperationException(
                getClass().getName()
                        + " is not a JDBC database: it has no statements to prepare or run. "
                        + "A database that is not JDBC implements executeInto(sql, processor); a "
                        + "JDBC one implements execute(sql, Consumer<PreparedStatement>) and "
                        + "execute(PreparedStatement, processor).");
    }
}
