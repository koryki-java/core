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
package ai.koryki.antlr;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.LineNumberReader;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.antlr.v4.runtime.BailErrorStrategy;
import org.antlr.v4.runtime.BufferedTokenStream;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Lexer;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenStream;
import org.antlr.v4.runtime.atn.PredictionMode;
import org.antlr.v4.runtime.misc.ParseCancellationException;
import org.antlr.v4.runtime.tree.ParseTree;

public abstract class AbstractReader<L extends Lexer, P extends Parser, C extends ParseTree> {

    private ParserLimits limits = ParserLimits.DEFAULT;

    private L lexer;
    private P parser;
    private CharStream cs;
    private LineNumberReader lnr;
    private List<Interval> panic = new ArrayList<>();

    private BufferedTokenStream tokens;
    private C script;
    private boolean abort;

    protected AbstractReader(Reader in, boolean abort) {
        // read on the first lex, not here: only then are the limits final
        lnr = new LineNumberReader(in);
        this.abort = abort;
    }

    protected AbstractReader(CharStream input, boolean abort) {
        cs = input;
        this.abort = abort;
    }

    protected AbstractReader(BufferedTokenStream tokens, List<Interval> panic, C script) {
        this.tokens = tokens;
        this.panic = panic;
        this.script = script;
    }

    protected abstract L createLexer(CharStream input);

    protected abstract P createParser(TokenStream tokens);

    protected abstract C parseQuery(P parser);

    protected FriendlyErrorStrategy errorStrategy() {
        return new FriendlyErrorStrategy();
    }

    public ParserLimits getLimits() {
        return limits;
    }

    /**
     * Sets the bounds for lexing and parsing. Takes effect only before the first call that lexes or
     * parses; a reader built from tokens already lexed keeps no limits at all.
     */
    public void setLimits(ParserLimits limits) {
        this.limits = Objects.requireNonNull(limits);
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
        long start = System.currentTimeMillis();
        if (!parseFast()) {
            parseFully();
        }
        parseduration = System.currentTimeMillis() - start;
    }

    /**
     * The first of two stages: SLL prediction, which does not look at the context a rule was called
     * from and is many times faster where the grammar reads the same text in more than one way. A
     * tree it builds without an error is the tree full prediction builds. It gives up at the first
     * thing it cannot read, which is a syntax error or a place that needs that context, and says so
     * by returning false; it reports nothing itself.
     */
    private boolean parseFast() {
        P fast = createParser(tokens);
        fast.removeErrorListeners();
        fast.setErrorHandler(new BailErrorStrategy());
        fast.getInterpreter().setPredictionMode(PredictionMode.SLL);
        fast.addParseListener(new DepthLimit(fast, getLimits().maxDepth()));
        try {
            script = parseQuery(fast);
        } catch (ParseCancellationException | LimitExceededException e) {
            tokens.seek(0);
            return false;
        }
        parser = fast;
        return true;
    }

    /** The second stage: full prediction, with recovery and the messages for the writer. */
    @SuppressWarnings("unchecked")
    private void parseFully() {
        parser = createParser(tokens);
        parser.removeErrorListeners();
        parser.setErrorHandler(errorStrategy());
        MsgErrorListener listener = new MsgErrorListener(abort);
        parser.addErrorListener(listener);
        DepthLimit depth = new DepthLimit(parser, getLimits().maxDepth());
        parser.addParseListener(depth);
        try {
            script = parseQuery(parser);
        } catch (LimitExceededException e) {
            if (abort) {
                throw e;
            }
            // the tree so far: the panic says it is incomplete, as after any syntax error
            script = (C) depth.getRoot();
            panic.add(e.getInterval());
        }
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
        lexer = createLexer(input);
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

    public L getLexer() {
        if (tokens == null) {
            lex();
        }
        return lexer;
    }

    public BufferedTokenStream getTokens() {
        if (tokens == null) {
            lex();
        }
        return tokens;
    }

    public P getParser() {
        if (parser == null) {
            parse();
        }
        return parser;
    }

    public C getCtx() {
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

    public List<Interval> getPanic() {
        return panic;
    }

    public boolean isAbort() {
        return abort;
    }

    public void setAbort(boolean abort) {
        this.abort = abort;
    }

    public int getTokenCount() {
        return getTokens() != null ? getTokens().size() : -1;
    }

    public String getDescription() {
        return getComment(getCtx());
    }

    public String getComment(ParseTree node) {
        List<Token> hiddenTokens = getTokens().getHiddenTokensToLeft(node.getSourceInterval().a);

        StringBuilder b = new StringBuilder();
        if (hiddenTokens != null) {

            for (Token t : hiddenTokens) {

                String c = trimComment(t.getText());
                if (c.isEmpty()) {
                    continue;
                }
                if (b.length() > 0) {
                    b.append(Text.NL);
                }
                b.append(c);
            }
        }
        return b.length() > 0 ? b.toString() : null;
    }

    private String trimComment(String c) {

        if (c.startsWith("/*") && c.endsWith("*/")) {
            c = c.substring(2, c.length() - 2).trim();
            return c;
        } else if (c.startsWith("//")) {
            c = c.trim();
            return c.substring(2);
        } else if (c.trim().isEmpty()) {
            return "";
        } else {
            return c.trim();
        }
    }

    public static String readResource(String resource) {
        try {
            return readStream(AbstractReader.class.getResourceAsStream(resource));
        } catch (IOException e) {
            throw new KorykiaiException(e);
        }
    }

    public static String readStream(InputStream in) throws IOException {
        return readStream(in, StandardCharsets.UTF_8);
    }

    public static String readStream(InputStream in, Charset cs) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        in.transferTo(result);
        return result.toString(cs);
    }
}
