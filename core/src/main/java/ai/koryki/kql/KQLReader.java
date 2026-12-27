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
import ai.koryki.antlr.CharLimit;
import ai.koryki.antlr.DepthLimit;
import ai.koryki.antlr.FriendlyErrorStrategy;
import ai.koryki.antlr.Interval;
import ai.koryki.antlr.KorykiaiException;
import ai.koryki.antlr.LimitExceededException;
import ai.koryki.antlr.Message;
import ai.koryki.antlr.MsgErrorListener;
import ai.koryki.antlr.TokenLimit;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.BufferedTokenStream;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CommonTokenStream;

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

    private KQLLexer lexer;
    private KQLParser parser;
    private CharStream cs;
    private LineNumberReader lnr;
    private List<Interval> panic = new ArrayList<>();

    private BufferedTokenStream tokens;
    private KQLParser.QueryContext script;
    private boolean abort;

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

    public KQLReader(Reader in, boolean abort) throws IOException {
        // read on the first lex, not here: only then are the limits final
        lnr = new LineNumberReader(in);
        this.abort = abort;
    }

    public KQLReader(CharStream input, boolean abort) {

        cs = input;
        this.abort = abort;
    }

    public KQLReader(
            BufferedTokenStream tokens, List<Interval> panic, KQLParser.QueryContext script) {

        this.tokens = tokens;
        this.panic = panic;
        this.script = script;
    }

    /**
     * What the lexer could not recognize; while there is any, the parser's errors are echoes of it.
     */
    private List<Interval> lexerPanic = List.of();

    private void addParserPanic(MsgErrorListener listener) {
        if (lexerPanic.isEmpty()) {
            panic.addAll(listener.getPanic());
        }
    }

    private long lexduration;
    private long parseduration;

    private void parse() {
        if (script != null) {
            return;
        }
        lex();
        // parsing
        parser = new KQLParser(tokens);
        parser.removeErrorListeners();
        parser.setErrorHandler(new FriendlyErrorStrategy(NAMES));
        MsgErrorListener listener = new MsgErrorListener(abort);
        parser.addErrorListener(listener);
        DepthLimit depth = new DepthLimit(parser, getLimits().maxDepth());
        parser.addParseListener(depth);
        long start = System.currentTimeMillis();
        try {
            script = parser.query();
        } catch (LimitExceededException e) {
            if (abort) {
                throw e;
            }
            // the tree so far: the panic says it is incomplete, as after any syntax error
            script = (KQLParser.QueryContext) depth.getRoot();
            panic.add(e.getInterval());
        }
        parseduration = System.currentTimeMillis() - start;
        addParserPanic(listener);
    }

    private void lex() {
        if (tokens != null) {
            return;
        }
        long start = System.currentTimeMillis();

        CharLimit chars = new CharLimit(getLimits().maxChars(), abort);
        CharStream input;
        try {
            input = cs != null ? chars.check(cs) : chars.read(lnr);
        } catch (IOException e) {
            throw new KorykiaiException(e);
        }
        lexer = new KQLLexer(input);
        lexer.removeErrorListeners();
        MsgErrorListener listener = new MsgErrorListener(abort);
        lexer.addErrorListener(listener);
        TokenLimit limit = new TokenLimit(lexer, getLimits().maxTokens(), abort);
        tokens = new CommonTokenStream(limit);
        // Lex everything now, not on demand while parsing: every unrecognized input is then known
        // before the parser sees a token stream with holes in it.
        ((CommonTokenStream) tokens).fill();
        lexduration = System.currentTimeMillis() - start;
        lexerPanic = new ArrayList<>(chars.getPanic());
        lexerPanic.addAll(listener.getPanic());
        lexerPanic.addAll(limit.getPanic());
        panic.addAll(lexerPanic);
    }

    @Override
    public KQLLexer getLexer() {
        if (tokens == null) {
            lex();
        }
        return lexer;
    }

    @Override
    public BufferedTokenStream getTokens() {
        if (tokens == null) {
            lex();
        }
        return tokens;
    }

    @Override
    public KQLParser getParser() {
        if (parser == null) {
            parse();
        }
        return parser;
    }

    @Override
    public KQLParser.QueryContext getCtx() {
        return getQuery();
    }

    public KQLParser.QueryContext getQuery() {
        if (script == null) {
            parse();
        }
        return script;
    }

    /** The lines read from a {@link Reader} input, once it is lexed; -1 for any other input. */
    public int getLinesOfCode() {

        return lnr != null ? lnr.getLineNumber() : -1;
    }

    public long getLexduration() {
        return lexduration;
    }

    public long getParseduration() {
        return parseduration;
    }

    public long getDuration() {
        return getLexduration() + getParseduration();
    }

    @Override
    public List<Interval> getPanic() {
        return panic;
    }

    public boolean isAbort() {
        return abort;
    }

    public void setAbort(boolean abort) {
        this.abort = abort;
    }
}
