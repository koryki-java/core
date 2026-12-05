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
package ai.koryki.mariadb.temporal;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.databases.cases.ListWithSqlResult;
import ai.koryki.databases.cases.ModelZoneContract;
import ai.koryki.databases.cases.StableFormat;
import ai.koryki.iql.LinkResolver;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.HeaderInfo;
import ai.koryki.mariadb.MariadbUnavailable;
import ai.koryki.mariadb.iql.SqlQueryRenderer;
import ai.koryki.mariadb.northwind.NorthwindMariadb;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.Locale;

/**
 * The model-zone contract on Mariadb: a non-UTC model zone end to end, {@code today()}, {@code
 * now()}, instants, epochs, declared zones and DATE, over the bed {@code check_temporal} created by
 * its {@code data_check_temporal} script.
 */
@MariadbUnavailable
public class ModelZoneTest extends ModelZoneContract {

    private static final String DB = "/ai/koryki/mariadb/databases/temporal";
    private static final String MODEL = DB + "/model";

    @Override
    protected Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> newEngine(ZoneId zone) {
        try {
            Locale locale = Locale.ENGLISH;
            LinkResolver resolver =
                    new LinkResolver(
                            locale, CatalogLoader.db(DB), CatalogLoader.model(MODEL, locale), true);
            return EngineBuilder.headers(
                            new NorthwindMariadb<ListWithSqlResult<HeaderInfo>>(zone),
                            resolver,
                            () -> new SqlQueryRenderer(zone))
                    .valueFormat(new StableFormat(Locale.ROOT))
                    .build();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A MariaDB {@code TIMESTAMP} is an instant that the session shows in its own zone, so a
     * wall-clock stored in one shifts with the model zone the session is pinned to. A wall-clock
     * belongs in a {@code DATETIME}; the cases that read one skip while the bed still has it as a
     * {@code TIMESTAMP}. Migrate a bed created before the fixture changed with, under a UTC session
     * ({@code SET time_zone = '+00:00'}): {@code ALTER TABLE check_temporal MODIFY
     * timestamp_timestamp DATETIME NULL, MODIFY ts_new_york DATETIME NULL, MODIFY
     * time_from_timestamp DATETIME NULL, MODIFY ts_diff_base DATETIME NULL, MODIFY ts_diff_intraday
     * DATETIME NULL, MODIFY ts_diff_multiday DATETIME NULL}. The Trino module reads the same
     * database.
     */
    @Override
    protected void assumeNaiveColumnsAreWallClocks() {
        for (String column : java.util.List.of("ts_new_york", "ts_diff_base")) {
            String type = columnType(column);
            assumeTrue(
                    "DATETIME".equalsIgnoreCase(type),
                    "check_temporal."
                            + column
                            + " is a "
                            + type
                            + " in this database: a wall-clock column must be a DATETIME, see the"
                            + " ALTER TABLE in the Javadoc of ModelZoneTest");
        }
    }

    private static String columnType(String column) {
        try (NorthwindMariadb<ListWithSqlResult<HeaderInfo>> db =
                        new NorthwindMariadb<>(ZoneId.of("UTC"));
                ResultSet rs = db.getMetadata().getColumns(null, null, "check_temporal", column)) {
            assertTrue(rs.next(), "check_temporal." + column);
            return rs.getString("TYPE_NAME");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
