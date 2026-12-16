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

import java.util.List;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.Lexer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenFactory;
import org.antlr.v4.runtime.TokenSource;

/**
 * A lexer that stops after {@code max} tokens. With {@code abort} it throws a {@link
 * LimitExceededException}; without, it records the panic and ends the token stream there, so the
 * rest of the input is never lexed.
 */
public final class TokenLimit implements TokenSource {

    private final Lexer lexer;
    private final int max;
    private final boolean abort;

    private int count;
    private Interval panic;

    public TokenLimit(Lexer lexer, int max, boolean abort) {
        this.lexer = lexer;
        this.max = max;
        this.abort = abort;
    }

    @Override
    public Token nextToken() {
        Token t = lexer.nextToken();
        if (t.getType() == Token.EOF || ++count <= max) {
            return t;
        }
        Interval i =
                new Interval(
                        t.getStartIndex(),
                        Math.max(t.getStartIndex(), t.getStopIndex()),
                        "the query is too long: more than " + max + " tokens",
                        t.getLine(),
                        t.getCharPositionInLine() + 1,
                        List.of(),
                        List.of());
        if (abort) {
            throw new LimitExceededException(i);
        }
        panic = i;
        // skip the rest of the input: the lexer then ends the stream with its own EOF token
        CharStream input = lexer.getInputStream();
        input.seek(input.size());
        return lexer.nextToken();
    }

    /** The limit as a panic, if it was crossed; empty otherwise. */
    public List<Interval> getPanic() {
        return panic == null ? List.of() : List.of(panic);
    }

    @Override
    public int getLine() {
        return lexer.getLine();
    }

    @Override
    public int getCharPositionInLine() {
        return lexer.getCharPositionInLine();
    }

    @Override
    public CharStream getInputStream() {
        return lexer.getInputStream();
    }

    @Override
    public String getSourceName() {
        return lexer.getSourceName();
    }

    @Override
    public void setTokenFactory(TokenFactory<?> factory) {
        lexer.setTokenFactory(factory);
    }

    @Override
    public TokenFactory<?> getTokenFactory() {
        return lexer.getTokenFactory();
    }
}
