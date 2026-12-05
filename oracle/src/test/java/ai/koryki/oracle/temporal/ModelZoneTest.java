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
package ai.koryki.oracle.temporal;

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.databases.cases.ListWithSqlResult;
import ai.koryki.databases.cases.ModelZoneContract;
import ai.koryki.databases.cases.StableFormat;
import ai.koryki.iql.LinkResolver;
import ai.koryki.kql.Engine;
import ai.koryki.kql.EngineBuilder;
import ai.koryki.kql.HeaderInfo;
import ai.koryki.oracle.OracleUnavailable;
import ai.koryki.oracle.iql.SqlQueryRenderer;
import ai.koryki.oracle.northwind.NorthwindOracle;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.Locale;

/**
 * The model-zone contract on Oracle: a non-UTC model zone end to end, {@code today()}, {@code
 * now()}, instants, epochs, declared zones and DATE, over the bed {@code check_temporal} created by
 * its {@code data_check_temporal} script.
 */
@OracleUnavailable
public class ModelZoneTest extends ModelZoneContract {

    private static final String DB = "/ai/koryki/oracle/databases/temporal";
    private static final String MODEL = DB + "/model";

    @Override
    protected Engine<HeaderInfo, ListWithSqlResult<HeaderInfo>> newEngine(ZoneId zone) {
        try {
            Locale locale = Locale.ENGLISH;
            LinkResolver resolver =
                    new LinkResolver(
                            locale, CatalogLoader.db(DB), CatalogLoader.model(MODEL, locale), true);
            return EngineBuilder.headers(
                            new NorthwindOracle<ListWithSqlResult<HeaderInfo>>(zone),
                            resolver,
                            () -> new SqlQueryRenderer(zone))
                    .valueFormat(new StableFormat(Locale.ROOT))
                    .build();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
