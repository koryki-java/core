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
package ai.koryki.trino.temporal;

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.databases.cases.ListWithSqlResult;
import ai.koryki.databases.cases.ModelZoneContract;
import ai.koryki.databases.cases.StableFormat;
import ai.koryki.iql.LinkResolver;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.Headers;
import ai.koryki.trino.TrinoUnavailable;
import ai.koryki.trino.iql.SqlQueryRenderer;
import ai.koryki.trino.northwind.NorthwindTrino;
import ai.koryki.trino.northwind.TrinoMemory;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.Locale;

/**
 * The temporal suite reads {@code check_temporal} through the MariaDB connector, where an instant
 * arrives as a naive {@code timestamp}. These cases are about instants, so their bed lies in the
 * memory catalog, which keeps the zone.
 */
@TrinoUnavailable
public class ModelZoneTest extends ModelZoneContract {

    private static final String DB = "/ai/koryki/trino/databases/temporal";
    private static final String MODEL = DB + "/model";
    private static final String SCRIPT = "/ai/koryki/trino/temporal/data_check_temporal.sql";

    private static boolean created;

    /** A connection to the memory catalog, with the bed recreated once per test JVM. */
    private static synchronized Connection bed() throws SQLException {
        Connection connection = TrinoMemory.connection();
        if (!created) {
            TrinoMemory.run(connection, SCRIPT);
            created = true;
        }
        return connection;
    }

    @Override
    protected Engine<Headers, ListWithSqlResult<Headers>> newEngine(ZoneId zone) {
        try {
            Locale locale = Locale.ENGLISH;
            LinkResolver resolver =
                    new LinkResolver(
                            locale, CatalogLoader.db(DB), CatalogLoader.model(MODEL, locale), true);
            return EngineBuilder.headers(
                            new NorthwindTrino<ListWithSqlResult<Headers>>("temporal", bed(), zone),
                            resolver,
                            () -> new SqlQueryRenderer(zone))
                    .valueFormat(new StableFormat(Locale.ROOT))
                    .build();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
