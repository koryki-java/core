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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.antlr.Interval;
import ai.koryki.antlr.LimitExceededException;
import ai.koryki.antlr.PanicException;
import ai.koryki.antlr.ParserLimits;
import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.IQLReader;
import ai.koryki.iql.SqlQueryRenderer;
import java.io.IOException;
import java.io.Reader;
import java.time.ZoneId;
import java.util.List;
import org.antlr.v4.runtime.CharStreams;
import org.junit.jupiter.api.Test;

/**
 * A hostile query is refused with a syntax error, not with a {@link StackOverflowError} or an
 * exhausted heap: before the limits, 5,000 nested parentheses overflowed the parser's stack and a
 * chain of 10,000 ORs the renderer's.
 */
class ParserLimitsTest {

    private static final String SIMPLE = "FIND customers c FETCH c.company_name";

    private static String kqlParens(int n) {
        return "FIND customers c FILTER c.country = "
                + "(".repeat(n)
                + "'x'"
                + ")".repeat(n)
                + " FETCH c.company_name";
    }

    private static String kqlOrChain(int n) {
        return "FIND customers c FILTER c.country = 'x'"
                + " OR c.country = 'y'".repeat(n)
                + " FETCH c.company_name";
    }

    private static String iqlParens(int n) {
        return "SELECT customers c OUT c.company_name FILTER c.country = "
                + "(".repeat(n)
                + "'x'"
                + ")".repeat(n);
    }

    private static ParserLimits chars(int maxChars) {
        return new ParserLimits(
                ParserLimits.DEFAULT.maxDepth(), ParserLimits.DEFAULT.maxTokens(), maxChars);
    }

    /** "FIND " and then spaces without end, counting what was read. */
    private static final class EndlessReader extends Reader {
        private long read;

        @Override
        public int read(char[] buffer, int off, int len) {
            for (int i = 0; i < len; i++) {
                buffer[off + i] = read + i < 5 ? "FIND ".charAt((int) (read + i)) : ' ';
            }
            read += len;
            return len;
        }

        @Override
        public void close() {}
    }

    private static List<Interval> panic(KQLReader reader) {
        reader.getQuery();
        return reader.getPanic();
    }

    private static List<Interval> panic(IQLReader reader) {
        reader.getQuery();
        return reader.getPanic();
    }

    private static void assertOnePanic(List<Interval> panic, String expected) {
        assertEquals(1, panic.size(), panic.toString());
        assertTrue(panic.get(0).getMsg().contains(expected), panic.get(0).getMsg());
        assertTrue(panic.get(0).hasPosition(), panic.get(0).toString());
    }

    @Test
    void anOrdinaryQueryIsWellInsideTheDefaults() throws IOException {
        assertEquals(List.of(), panic(new KQLReader(kqlParens(50))));
        assertEquals(List.of(), panic(new KQLReader(kqlOrChain(50))));
        assertEquals(List.of(), panic(new IQLReader(iqlParens(50))));
    }

    @Test
    void deepNestingIsAPanicNotAStackOverflow() throws IOException {
        assertOnePanic(panic(new KQLReader(kqlParens(5_000))), "nested too deeply");
        assertOnePanic(panic(new IQLReader(iqlParens(5_000))), "nested too deeply");
    }

    @Test
    void theDepthPanicPointsAtTheTokenThatCrossedTheLimit() throws IOException {
        Interval i = panic(new KQLReader(kqlParens(5_000))).get(0);

        assertEquals(1, i.getLine());
        // FILTER c.country = ( starts at column 37; the parser stops some levels into the parens
        assertTrue(i.getCol() > 37 && i.getCol() < 37 + ParserLimits.DEFAULT.maxDepth(), "" + i);
    }

    @Test
    void aLeftRecursiveChainCountsEveryLevel() throws IOException {
        // the parser builds this in a loop, but every walker of the tree recurses once per OR
        assertOnePanic(panic(new KQLReader(kqlOrChain(1_000))), "nested too deeply");
    }

    @Test
    void withAbortTheDepthLimitThrows() throws IOException {
        LimitExceededException e =
                assertThrows(
                        LimitExceededException.class,
                        () -> new KQLReader(kqlParens(5_000), true).getQuery());
        assertTrue(e.getMessage().contains("nested too deeply"), e.getMessage());
        assertThrows(
                LimitExceededException.class,
                () -> new IQLReader(iqlParens(5_000), true).getQuery());
    }

    @Test
    void tooManyTokensIsAPanic() throws IOException {
        KQLReader kql = new KQLReader(SIMPLE);
        kql.setLimits(
                new ParserLimits(
                        ParserLimits.DEFAULT.maxDepth(), 5, ParserLimits.DEFAULT.maxChars()));
        assertOnePanic(panic(kql), "more than 5 tokens");

        IQLReader iql = new IQLReader(iqlParens(1));
        iql.setLimits(
                new ParserLimits(
                        ParserLimits.DEFAULT.maxDepth(), 5, ParserLimits.DEFAULT.maxChars()));
        assertOnePanic(panic(iql), "more than 5 tokens");
    }

    @Test
    void theLexerStopsAtTheTokenLimit() throws IOException {
        // one million ORs: lexed in full, the stream would hold eight million tokens
        KQLReader reader = new KQLReader(kqlOrChain(1_000_000));
        reader.setLimits(chars(Integer.MAX_VALUE));
        reader.getQuery();

        assertEquals(ParserLimits.DEFAULT.maxTokens() + 1, reader.getTokenCount()); // with EOF
        assertTrue(
                reader.getPanic().stream().anyMatch(i -> i.getMsg().contains("too long")),
                reader.getPanic().toString());
    }

    @Test
    void withAbortTheTokenLimitThrows() throws IOException {
        KQLReader reader = new KQLReader(SIMPLE, true);
        reader.setLimits(
                new ParserLimits(
                        ParserLimits.DEFAULT.maxDepth(), 5, ParserLimits.DEFAULT.maxChars()));

        LimitExceededException e = assertThrows(LimitExceededException.class, reader::getQuery);
        assertTrue(e.getMessage().contains("too long"), e.getMessage());
        assertEquals(1, e.getLine());
    }

    @Test
    void limitsCanBeRaised() throws IOException {
        KQLReader reader = new KQLReader(kqlParens(500));
        reader.setLimits(
                new ParserLimits(
                        1_000, ParserLimits.DEFAULT.maxTokens(), ParserLimits.DEFAULT.maxChars()));

        assertEquals(List.of(), panic(reader));
    }

    @Test
    void limitsMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new ParserLimits(0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new ParserLimits(1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new ParserLimits(1, 1, 0));
    }

    @Test
    void theTranspilerRefusesAHostileQueryWithAPanic() throws IOException {
        var resolver = NorthwindService.resolver();
        for (String kql : List.of(kqlParens(5_000), kqlOrChain(10_000))) {
            PanicException e =
                    assertThrows(
                            PanicException.class,
                            () ->
                                    KQLTranspiler.builder(kql, resolver)
                                            .functions(
                                                    DuckdbBaseDialect.INSTANCE
                                                            .getFunctionRenderer())
                                            .build()
                                            .getSql(
                                                    new SqlQueryRenderer(
                                                            DuckdbBaseDialect.INSTANCE,
                                                            ZoneId.of("UTC"))));
            // the chain is also too long; either limit refuses it
            assertTrue(
                    e.getMessage().contains("nested too deeply")
                            || e.getMessage().contains("too long"),
                    e.getMessage());
        }
    }

    @Test
    void tooManyCharactersIsAPanicAndNothingIsLexed() throws IOException {
        KQLReader kql = new KQLReader(SIMPLE);
        kql.setLimits(chars(10));
        assertOnePanic(panic(kql), "more than 10 characters");
        assertEquals(1, kql.getTokenCount()); // EOF alone

        IQLReader iql = new IQLReader(iqlParens(1));
        iql.setLimits(chars(10));
        assertOnePanic(panic(iql), "more than 10 characters");
    }

    @Test
    void theCharacterPanicSaysWhereTheLimitFalls() throws IOException {
        KQLReader reader = new KQLReader("FIND customers c\nFETCH c.company_name");
        reader.setLimits(chars(20));
        Interval i = panic(reader).get(0);

        // 17 characters on line 1 with its newline, so the 21st is the 4th of line 2
        assertEquals(2, i.getLine());
        assertEquals(4, i.getCol());
    }

    @Test
    void anInputIsNotReadPastTheCharacterLimit() throws IOException {
        EndlessReader endless = new EndlessReader();
        KQLReader reader = new KQLReader(endless, false);
        reader.setLimits(chars(1_000));

        assertOnePanic(panic(reader), "more than 1000 characters");
        // the limit and one character more, plus at most the buffer of the LineNumberReader
        assertTrue(endless.read <= 1_001 + 8_192, "read " + endless.read);
    }

    @Test
    void theCharacterLimitAppliesToACharStreamToo() {
        KQLReader reader = new KQLReader(CharStreams.fromString(SIMPLE), false);
        reader.setLimits(chars(10));

        assertOnePanic(panic(reader), "more than 10 characters");
    }

    @Test
    void withAbortTheCharacterLimitThrows() throws IOException {
        KQLReader reader = new KQLReader(SIMPLE, true);
        reader.setLimits(chars(10));

        LimitExceededException e = assertThrows(LimitExceededException.class, reader::getQuery);
        assertTrue(e.getMessage().contains("more than 10 characters"), e.getMessage());
    }

    @Test
    void anInputAtTheCharacterLimitIsAccepted() throws IOException {
        KQLReader reader = new KQLReader(SIMPLE);
        reader.setLimits(chars(SIMPLE.length()));

        assertEquals(List.of(), panic(reader));
    }

    @Test
    void systemPropertiesSetTheDefaults() {
        try {
            System.setProperty(ParserLimits.MAX_DEPTH_PROPERTY, "50");
            System.setProperty(ParserLimits.MAX_TOKENS_PROPERTY, " 1_000 ");
            System.setProperty(ParserLimits.MAX_CHARS_PROPERTY, "4000");

            assertEquals(new ParserLimits(50, 1_000, 4_000), ParserLimits.fromSystemProperties());
        } finally {
            clearProperties();
        }
    }

    @Test
    void anUnsetPropertyKeepsTheBuiltInValue() {
        try {
            System.setProperty(ParserLimits.MAX_CHARS_PROPERTY, "4000");
            System.setProperty(ParserLimits.MAX_TOKENS_PROPERTY, "");

            assertEquals(
                    new ParserLimits(
                            ParserLimits.BUILTIN_MAX_DEPTH, ParserLimits.BUILTIN_MAX_TOKENS, 4_000),
                    ParserLimits.fromSystemProperties());
        } finally {
            clearProperties();
        }
    }

    @Test
    void aMistypedPropertyFailsInsteadOfFallingBack() {
        for (String bad : List.of("many", "0", "-5", "1e6")) {
            try {
                System.setProperty(ParserLimits.MAX_DEPTH_PROPERTY, bad);

                IllegalArgumentException e =
                        assertThrows(
                                IllegalArgumentException.class, ParserLimits::fromSystemProperties);
                assertTrue(e.getMessage().contains(ParserLimits.MAX_DEPTH_PROPERTY), bad);
            } finally {
                clearProperties();
            }
        }
    }

    private static void clearProperties() {
        System.clearProperty(ParserLimits.MAX_DEPTH_PROPERTY);
        System.clearProperty(ParserLimits.MAX_TOKENS_PROPERTY);
        System.clearProperty(ParserLimits.MAX_CHARS_PROPERTY);
    }
}
