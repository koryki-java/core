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

import ai.koryki.antlr.AbstractReader;
import ai.koryki.antlr.FriendlyErrorStrategy;
import ai.koryki.antlr.Interval;
import ai.koryki.antlr.Message;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.BufferedTokenStream;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.TokenStream;

public class KQLReader extends AbstractReader<KQLLexer, KQLParser, KQLParser.QueryContext> {

    /** What a writer calls the grammar's tokens that have no fixed spelling. */
    private static final Map<String, Message> NAMES =
            Map.of(
                    "SELECTOR_INT", Message.plain("@index"),
                    "SELECTOR_ID", Message.plain("@name"),
                    "SELECTOR_NAME", Message.plain("@'name'"),
                    "DATE_STRING", Message.of("token.date"),
                    "TIME_STRING", Message.of("token.time"),
                    "TIMESTAMP_STRING", Message.of("token.timestamp"),
                    "DURATION", Message.of("token.duration"),
                    "PLACEHOLDER", Message.of("token.placeholder"));

    public KQLReader(String sql) throws IOException {

        this(new StringReader(sql), false);
    }

    public KQLReader(String sql, boolean abort) throws IOException {

        this(new StringReader(sql), abort);
    }

    public KQLReader(File in) throws IOException {
        this(new FileInputStream(in), StandardCharsets.UTF_8);
    }

    public KQLReader(InputStream in, boolean abort) throws IOException {
        this(in, StandardCharsets.UTF_8, abort);
    }

    public KQLReader(InputStream in) throws IOException {
        this(in, StandardCharsets.UTF_8);
    }

    public KQLReader(InputStream in, Charset cs) throws IOException {

        this(new InputStreamReader(in, cs), false);
    }

    public KQLReader(InputStream in, Charset cs, boolean abort) throws IOException {

        this(new InputStreamReader(in, cs), abort);
    }

    public KQLReader(Reader in, boolean abort) {
        super(in, abort);
    }

    public KQLReader(CharStream input, boolean abort) {
        super(input, abort);
    }

    public KQLReader(
            BufferedTokenStream tokens, List<Interval> panic, KQLParser.QueryContext script) {
        super(tokens, panic, script);
    }

    @Override
    protected KQLLexer createLexer(CharStream input) {
        return new KQLLexer(input);
    }

    @Override
    protected KQLParser createParser(TokenStream tokens) {
        return new KQLParser(tokens);
    }

    @Override
    protected KQLParser.QueryContext parseQuery(KQLParser parser) {
        return parser.query();
    }

    @Override
    protected FriendlyErrorStrategy errorStrategy() {
        return new FriendlyErrorStrategy(NAMES);
    }

    public KQLParser.QueryContext getQuery() {
        return getCtx();
    }
}
