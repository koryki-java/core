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

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ErrorNode;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.ParseTreeListener;
import org.antlr.v4.runtime.tree.TerminalNode;

/**
 * Stops a parser that nests more than {@code max} grammar rules, before the recursion reaches the
 * end of the stack. It throws a {@link LimitExceededException} out of the parser, which is no
 * {@link org.antlr.v4.runtime.RecognitionException}: error recovery does not swallow it.
 *
 * <p>The depth is that of the finished tree. A plain count of rule entries misses the levels of a
 * left-recursive rule: the parser builds {@code a OR b OR c ...} in a loop and reports each step as
 * leaving one context and entering the next, so the stack stays flat while the tree grows one level
 * per operator -- and every walker of the tree afterwards recurses once per level. Hence each
 * context's height is taken when it is left, and its depth plus its height is checked as well.
 */
public final class DepthLimit implements ParseTreeListener {

    private final Parser parser;
    private final int max;

    private int depth;
    private ParserRuleContext root;

    /**
     * Heights of the contexts left but not yet collected by their parent: the subtree below each,
     * in levels, itself included.
     */
    private final Map<ParserRuleContext, Integer> heights = new IdentityHashMap<>();

    public DepthLimit(Parser parser, int max) {
        this.parser = parser;
        this.max = max;
    }

    @Override
    public void enterEveryRule(ParserRuleContext ctx) {
        if (root == null) {
            root = ctx;
        }
        if (++depth > max) {
            throw exceeded();
        }
    }

    @Override
    public void exitEveryRule(ParserRuleContext ctx) {
        int height = 1;
        if (ctx.children != null) {
            for (ParseTree child : ctx.children) {
                if (child instanceof ParserRuleContext c) {
                    Integer h = heights.remove(c);
                    height = Math.max(height, (h == null ? 1 : h) + 1);
                }
            }
        }
        heights.put(ctx, height);
        // depth counts ctx and its ancestors; its deepest descendant lies height - 1 below it
        if (depth + height - 1 > max) {
            throw exceeded();
        }
        depth--;
    }

    private LimitExceededException exceeded() {
        Token t = parser.getCurrentToken();
        return new LimitExceededException(
                new Interval(
                        t.getTokenIndex(),
                        t.getTokenIndex(),
                        "the query is nested too deeply: more than " + max + " levels",
                        t.getLine(),
                        t.getCharPositionInLine() + 1,
                        List.of(),
                        List.of()));
    }

    @Override
    public void visitTerminal(TerminalNode node) {}

    @Override
    public void visitErrorNode(ErrorNode node) {}

    /** The context of the start rule: the parse tree so far, also after the limit stopped it. */
    public ParserRuleContext getRoot() {
        return root;
    }
}
