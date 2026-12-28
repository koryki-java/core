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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.catalog.CatalogLoader;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlQueryRenderer;
import ai.koryki.iql.SqlRenderer;
import ai.koryki.jdbc.ColumnInfo;
import ai.koryki.jdbc.Database;
import ai.koryki.jdbc.ListResult;
import ai.koryki.jdbc.Metric;
import ai.koryki.jdbc.ResultInfo;
import ai.koryki.jdbc.RowGrain;
import ai.koryki.quantity.Quantity;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * A description of a result of one's own, with narrower types for the columns and for the grain,
 * goes through {@link Generator}, {@link Engine} and {@link ListResult} and comes out in these
 * types.
 *
 * <p>That this compiles without a cast is half of the test: the one type parameter carries both.
 */
class ResultInfoTest {

    private static final String KQL = "FIND customers c FETCH c.customer_id, c.company_name name";

    private static final Supplier<SqlRenderer> RENDERER =
            () -> new SqlQueryRenderer(DuckdbBaseDialect.INSTANCE, ZoneId.of("UTC"));

    private static final class Measured extends HeaderInfo {
        @Override
        public Metric getMetric() {
            return new Metric("customers." + getHeader(), "metric of " + getHeader(), true);
        }

        String formula() {
            return "formula of " + getHeader();
        }
    }

    private record Key(Set<Integer> positions, String reason) implements RowGrain {
        @Override
        public boolean known() {
            return true;
        }

        @Override
        public boolean singleRow() {
            return positions.isEmpty();
        }

        @Override
        public boolean toldApartBy(Set<Integer> columns) {
            return columns.containsAll(positions);
        }
    }

    private record Described(List<Measured> columns, Key rowGrain) implements ResultInfo {
        static Described of(KQLTranspiler transpiler) {
            return new Described(
                    transpiler.infos(Measured::new), new Key(Set.of(0), "key of customers"));
        }
    }

    /** Answers every statement with one row and never looks at the description. */
    private static final class OneRow<D extends ResultInfo> implements Database<ListResult<D>> {
        @Override
        public void executeInto(String sql, ListResult<D> processor) {
            processor.append(List.of("ALFKI", "Alfreds"));
        }

        @Override
        public void close() {}
    }

    private static LinkResolver resolver() {
        return new LinkResolver(
                Locale.ENGLISH,
                CatalogLoader.db("/ai/koryki/databases/northwind"),
                CatalogLoader.model("/ai/koryki/databases/northwind/model", Locale.ENGLISH),
                true);
    }

    @Test
    void ownTypesComeOutWithoutACast() {
        Engine<Described, ListResult<Described>> engine =
                new EngineBuilder<Described, ListResult<Described>>(
                                new OneRow<>(), resolver(), RENDERER)
                        .info(Described::of)
                        .build();

        Described analyzed = engine.analyze(KQL);
        assertEquals("formula of name", analyzed.columns().get(1).formula());
        assertEquals("key of customers", analyzed.rowGrain().reason());

        ListResult<Described> result = engine.executeKQL(KQL, ListResult::new);
        assertEquals("formula of name", result.getInfo().columns().get(1).formula());
        assertEquals("key of customers", result.getInfo().rowGrain().reason());
        assertTrue(result.getInfo().rowGrain().toldApartBy(Set.of(0, 1)));
        assertFalse(result.getInfo().rowGrain().toldApartBy(Set.of(1)));
        assertEquals(result.getInfo().columns(), result.getColumns());
    }

    /** What only reads needs neither the concrete columns nor the concrete grain. */
    private static <D extends ResultInfo> String read(Generator<D> generator) {
        ResultInfo info = generator.analyze(KQL);
        Metric metric = info.columns().get(1).getMetric();
        return (metric == null ? null : metric.label()) + " " + info.rowGrain().known();
    }

    @Test
    void aReaderWorksOnTheInterfacesAlone() {
        assertEquals(
                "metric of name true", read(new Generator<>(resolver(), RENDERER, Described::of)));
        assertEquals("null false", read(new Generator<>(resolver(), RENDERER, Headers::of)));
    }

    @Test
    void aColumnNobodyAnalyzedClaimsNothing() {
        ColumnInfo column =
                new Generator<>(resolver(), RENDERER, Headers::of).analyze(KQL).columns().get(1);

        assertEquals("name", column.getHeader());
        assertNull(column.getAlias());
        assertNull(column.getMetric());
        assertSame(Quantity.UNKNOWN, column.getQuantity());
        assertNull(column.getGrain());
        assertFalse(column.isCyclic());
        assertNull(column.getOrder());
        assertFalse(column.isSplit());
    }

    @Test
    void aMetricWithoutALabelShowsItsName() {
        assertEquals("orders.revenue", new Metric("orders.revenue", null, true).label());
        assertEquals("orders.revenue", new Metric("orders.revenue", " ", true).label());
        assertEquals("Umsatz", new Metric("orders.revenue", "Umsatz", true).label());
    }

    @Test
    void headersSayNothingAboutTheRows() {
        RowGrain grain = new Headers(List.of()).rowGrain();

        assertSame(RowGrain.UNKNOWN, grain);
        assertFalse(grain.known());
        assertFalse(grain.singleRow());
        assertFalse(grain.toldApartBy(Set.of(0)));
    }

    @Test
    void bareSqlIsDescribedAsUnknownAndPrintsNoHeaderLine() {
        Engine<Headers, ListResult<Headers>> engine =
                EngineBuilder.headers(new OneRow<>(), resolver(), RENDERER).build();

        ListResult<ResultInfo> run = engine.runSql("SELECT 1");
        assertSame(ResultInfo.NONE, run.getInfo());
        assertEquals("\"ALFKI\", \"Alfreds\"\n", run.toCSV());
        assertEquals("\"ALFKI\", \"Alfreds\"\n", run.toSortedCSV());

        ListResult<Headers> executed = engine.executeSQL("SELECT 1", ListResult::new);
        assertNull(executed.getInfo());
        assertEquals(List.of(), executed.getColumns());
        assertEquals("\"ALFKI\", \"Alfreds\"\n", executed.toCSV());
    }

    @Test
    void anEngineNeedsADescription() {
        EngineBuilder<Headers, ListResult<Headers>> builder =
                new EngineBuilder<>(new OneRow<>(), resolver(), RENDERER);

        NullPointerException e = assertThrows(NullPointerException.class, builder::build);
        assertTrue(e.getMessage().contains("Headers::of"), e.getMessage());
    }
}
