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
package ai.koryki.iql;

import ai.koryki.antlr.AbstractReader;
import ai.koryki.antlr.Interval;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.antlr.v4.runtime.BufferedTokenStream;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.TokenStream;

public class IQLReader extends AbstractReader<IQLLexer, IQLParser, IQLParser.QueryContext> {

    public IQLReader(String sql) throws IOException {

        this(sql, false);
    }

    public IQLReader(String sql, boolean abort) throws IOException {

        this(new StringReader(sql), abort);
    }

    public IQLReader(File in) throws IOException {
        this(in, false);
    }

    public IQLReader(File in, boolean abort) throws IOException {
        this(new FileInputStream(in), StandardCharsets.UTF_8, abort);
    }

    public IQLReader(InputStream in) throws IOException {
        this(in, StandardCharsets.UTF_8, false);
    }

    public IQLReader(InputStream in, boolean abort) throws IOException {
        this(in, StandardCharsets.UTF_8, abort);
    }

    public IQLReader(InputStream in, Charset cs) throws IOException {
        this(in, cs, false);
    }

    public IQLReader(InputStream in, Charset cs, boolean abort) throws IOException {

        this(new InputStreamReader(in, cs), abort);
    }

    public IQLReader(Reader in) throws IOException {
        this(in, false);
    }

    public IQLReader(Reader in, boolean abort) {
        super(in, abort);
    }

    public IQLReader(CharStream input, boolean abort) {
        super(input, abort);
    }

    public IQLReader(
            BufferedTokenStream tokens, List<Interval> panic, IQLParser.QueryContext script) {
        super(tokens, panic, script);
    }

    @Override
    protected IQLLexer createLexer(CharStream input) {
        return new IQLLexer(input);
    }

    @Override
    protected IQLParser createParser(TokenStream tokens) {
        return new IQLParser(tokens);
    }

    @Override
    protected IQLParser.QueryContext parseQuery(IQLParser parser) {
        return parser.query();
    }

    public IQLParser.QueryContext getQuery() {
        return getCtx();
    }
}
