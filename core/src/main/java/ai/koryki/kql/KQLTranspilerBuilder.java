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
import ai.koryki.iql.functions.FunctionCatalog;

/**
 * Fluent assembly of a {@link KQLTranspiler} from the KQL source and its model {@link LinkResolver}
 * (which already carries the catalog locale), plus the optional validation {@link FunctionCatalog}.
 */
public final class KQLTranspilerBuilder {

    private final String kql;
    private final LinkResolver resolver;
    private FunctionCatalog functions;
    private ai.koryki.iql.SqlDialect dialect;
    private QueryRewriter rewriter;

    KQLTranspilerBuilder(String kql, LinkResolver resolver) {
        this.kql = kql;
        this.resolver = resolver;
    }

    public KQLTranspilerBuilder functions(FunctionCatalog functions) {
        this.functions = functions;
        return this;
    }

    public KQLTranspilerBuilder dialect(ai.koryki.iql.SqlDialect dialect) {
        this.dialect = dialect;
        return this;
    }

    /**
     * The rewriter to apply instead of the one of the resolver; {@link QueryRewriter#NONE} reads
     * the query as it is, for what needs the text the user wrote (formatting it).
     */
    public KQLTranspilerBuilder rewriter(QueryRewriter rewriter) {
        this.rewriter = rewriter;
        return this;
    }

    public KQLTranspiler build() {
        return new KQLTranspiler(
                kql,
                resolver,
                functions,
                dialect,
                rewriter != null ? rewriter : resolver.queryRewriter());
    }
}
