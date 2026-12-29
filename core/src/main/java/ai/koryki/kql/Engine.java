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

import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.SqlRenderer;
import ai.koryki.jdbc.Database;
import ai.koryki.jdbc.ListResult;
import ai.koryki.jdbc.ResultConsumer;
import ai.koryki.jdbc.ResultInfo;
import ai.koryki.jdbc.ValueFormat;
import java.sql.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** A {@link Generator} that also executes its queries. */
public class Engine<D extends ResultInfo, C extends ResultConsumer<D>> extends Generator<D> {

    private final Database<C> database;

    private final ValueFormat valueFormat;

    public Engine(
            Database<C> database,
            LinkResolver resolver,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info) {
        this(database, resolver, renderers, info, null);
    }

    public Engine(
            Database<C> database,
            LinkResolver resolver,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info,
            ValueFormat valueFormat) {
        this(database, resolver, renderers, info, valueFormat, null);
    }

    public Engine(
            Database<C> database,
            LinkResolver resolver,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info,
            ValueFormat valueFormat,
            String signature) {
        super(resolver, renderers, info, signature);
        this.database = database;
        this.valueFormat = valueFormat;
    }

    public Engine<D, C> withInfo(Function<KQLTranspiler, D> info) {
        return new Engine<>(
                database, getResolver(), renderers(), info, valueFormat, getSignature());
    }

    public Engine<D, C> withSignature(String signature) {
        return new Engine<>(
                database, getResolver(), renderers(), getInfo(), valueFormat, signature);
    }

    public <P extends C> P executeSQL(String sql, Supplier<P> processor) {
        return executeSQL(sql, processor, null);
    }

    public <P extends C> P executeSQL(
            String sql, Supplier<P> processor, Consumer<Statement> stmtConsumer) {
        try (P p = processor.get()) {

            if (valueFormat != null) {
                p.setValueFormat(valueFormat);
            }

            execute(sql, p, stmtConsumer);
            return p;
        }
    }

    /**
     * The one place that reaches the database. Without a statement hook the JDBC-free entry point
     * is enough -- {@link Database#executeInto} -- and that is what keeps a database that has no
     * statements usable here. With one, the JDBC route is the only one that has a statement to
     * offer.
     */
    private <P extends C> void execute(String sql, P p, Consumer<Statement> stmtConsumer) {
        if (stmtConsumer == null) {
            database.executeInto(sql, p);
            return;
        }
        database.execute(
                sql,
                s -> {
                    stmtConsumer.accept(s);
                    database.execute(s, p);
                });
    }

    public C executeKQL(String kql, Supplier<C> processor) {
        return executeKQL(kql, processor, null);
    }

    public C executeKQL(String kql, Supplier<C> processor, Consumer<Statement> stmtConsumer) {

        SqlRenderer renderer = getRenderer();
        KQLTranspiler transpiler = transpiler(kql, renderer);

        String sql = transpiler.getSql(renderer);

        C p = processor.get();

        p.setSql(sql);

        p.setInfo(getInfo().apply(transpiler));

        if (valueFormat != null) {
            p.setValueFormat(valueFormat);
        }

        execute(sql, p, stmtConsumer);
        return p;
    }

    public ListResult<ResultInfo> runSql(String sql) {
        ListResult<ResultInfo> r = new ListResult<>();
        r.setInfo(ResultInfo.NONE);
        execute(sql, collector(r), null);
        return r;
    }

    /**
     * Like {@link #runSql}, but into a result prepared by the caller — the only way to set the
     * TypeDescriptors and the format <em>before</em> decoding. Kept neutral: Engine needs to know
     * nothing about the caller for it.
     */
    public void runInto(String sql, ListResult<D> target) {
        execute(sql, collector(target), null);
    }

    @SuppressWarnings("unchecked")
    private C collector(ListResult<?> result) {
        // A Database invokes only ResultConsumer interface methods
        // (getColumns/metadata/append) on the processor, so a row-collecting
        // ListResult runs safely regardless of the engine's concrete C.
        return (C) result;
    }

    public Database<C> getDatabase() {
        return database;
    }

    public ValueFormat getValueFormat() {
        return valueFormat;
    }
}
