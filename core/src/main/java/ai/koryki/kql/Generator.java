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
import ai.koryki.jdbc.ResultInfo;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Everything a KQL query yields without a database: validate, format, translate to SQL, determine
 * what is known about the result.
 */
public class Generator<D extends ResultInfo> {

    private final LinkResolver resolver;
    private final Supplier<? extends SqlRenderer> renderers;

    private final Function<KQLTranspiler, D> info;

    private final String signature;

    /**
     * @param renderers makes the renderer for one operation; asked once for each, never kept. It
     *     has to hand out a renderer that nobody else holds -- {@code () -> new
     *     SqlQueryRenderer(dialect, zone)} -- or the generator is exactly as shareable as the one
     *     it hands out
     * @param info describes the result of a query, {@code Headers::of} for headers and types only
     */
    public Generator(
            LinkResolver resolver,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info) {
        this(resolver, renderers, info, null);
    }

    public Generator(
            LinkResolver resolver,
            Supplier<? extends SqlRenderer> renderers,
            Function<KQLTranspiler, D> info,
            String signature) {
        this.resolver = resolver;
        this.renderers = Objects.requireNonNull(renderers, "renderers");
        this.info = Objects.requireNonNull(info, "info");
        this.signature = signature;
    }

    Supplier<? extends SqlRenderer> renderers() {
        return renderers;
    }

    protected KQLTranspiler transpiler(String kql) {
        return transpiler(kql, getRenderer());
    }

    /**
     * The same, with the renderer the caller has: an operation that also renders takes one renderer
     * and uses it for both, so that the function catalog the query is checked against is the one it
     * is rendered with.
     */
    protected KQLTranspiler transpiler(String kql, SqlRenderer renderer) {
        return KQLTranspiler.builder(kql, resolver)
                .functions(renderer.getFunctionRenderer())
                .dialect(renderer.getDialect())
                .build();
    }

    public String toSql(String kql) {
        SqlRenderer renderer = getRenderer();
        return transpiler(kql, renderer).getSql(renderer);
    }

    public D analyze(String kql) {
        return info.apply(transpiler(kql));
    }

    /**
     * Validates without executing; returns the errors (empty = valid). Parse errors still throw.
     */
    public List<ai.koryki.iql.validate.Violation> validateKQL(String kql) {
        return transpiler(kql).errors();
    }

    public List<ai.koryki.iql.validate.Violation> warningsKQL(String kql) {
        return transpiler(kql).warnings();
    }

    public String formatKQL(String kql) {
        return formatKQL(kql, 0);
    }

    public String formatKQL(String kql, int maxlinesize) {
        // Without a function catalog and without a dialect, and therefore not via transpiler(kql):
        // formatting needs only the parse tree. Whoever hands in a query with an unknown function
        // should get it back readable rather than fail validation -- that is precisely the query
        // one wants to see formatted, in order to find the mistake.
        KQLTranspiler transpiler =
                KQLTranspiler.builder(kql, resolver).rewriter(QueryRewriter.NONE).build();

        KQLFormatter formatter =
                new KQLFormatter(transpiler.getCtx(), transpiler.getDescription())
                        .withMaxLineLength(maxlinesize);
        return formatter.format();
    }

    public LinkResolver getResolver() {
        return resolver;
    }

    /**
     * A renderer for one use. Made by the supplier the generator was built with, so a new one on
     * every call. Do not keep it, and do not give it to another thread.
     */
    public SqlRenderer getRenderer() {
        SqlRenderer renderer =
                Objects.requireNonNull(renderers.get(), "the renderer supplier returned null");
        renderer.setSignature(signature);
        return renderer;
    }

    public Function<KQLTranspiler, D> getInfo() {
        return info;
    }

    public Generator<D> withSignature(String signature) {
        return new Generator<>(resolver, renderers, info, signature);
    }

    public String getSignature() {
        return signature;
    }
}
