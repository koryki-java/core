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
import ai.koryki.trino.TrinoUnavailable;
import ai.koryki.trino.iql.SqlQueryRenderer;
import ai.koryki.trino.northwind.NorthwindTrino;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.ZoneId;
import java.util.Locale;

/**
 * The model-zone contract on Trino: a non-UTC model zone end to end, {@code today()}, {@code
 * now()}, instants, epochs, declared zones and DATE, over the bed {@code check_temporal} created by
 * its {@code data_check_temporal} script.
 */
@TrinoUnavailable
public class ModelZoneTest extends ModelZoneContract {

    private static final String DB = "/ai/koryki/trino/databases/temporal";
    private static final String MODEL = DB + "/model";

    @Override
    protected Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> newEngine(ZoneId zone) {
        try {
            Locale locale = Locale.ENGLISH;
            LinkResolver resolver =
                    new LinkResolver(
                            locale, CatalogLoader.db(DB), CatalogLoader.model(MODEL, locale), true);
            return EngineBuilder.headers(
                            new NorthwindTrino<ListWithSqlResult<HeaderInfo>>(zone),
                            resolver,
                            () -> new SqlQueryRenderer(zone))
                    .valueFormat(new StableFormat(Locale.ROOT))
                    .build();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Trino reads a MariaDB {@code TIMESTAMP} through its connector as a naive {@code timestamp}:
     * the instant is gone before the engine sees it, and no model zone can bring it back. A
     * zone-aware backend (PostgreSQL, Oracle, SQL Server, Snowflake) keeps it as a {@code timestamp
     * with time zone}. The cases that read an INSTANT column skip while the bed is naive.
     */
    @Override
    protected void assumeInstantColumnsKeepTheirInstant() {
        try (NorthwindTrino<ListWithSqlResult<HeaderInfo>> db =
                        new NorthwindTrino<>(ZoneId.of("UTC"));
                ResultSet rs =
                        db.getMetadata()
                                .getColumns(null, null, "check_temporal", "timestamp_zoned")) {
            assertTrue(rs.next(), "check_temporal.timestamp_zoned");
            assumeTrue(
                    rs.getInt("DATA_TYPE") == Types.TIMESTAMP_WITH_TIMEZONE,
                    "check_temporal.timestamp_zoned reaches Trino as "
                            + rs.getString("TYPE_NAME")
                            + ": the connector's backend has no zone-aware timestamp, so the INSTANT"
                            + " is already a naive wall-clock");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
