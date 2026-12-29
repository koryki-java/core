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

import java.util.Objects;
import org.antlr.v4.runtime.Token;

/**
 * One point in the query text the user wrote: <b>line and column are both 1-based</b>, and a
 * range's stop is exclusive — the same convention an editor uses.
 */
public class Position implements Comparable<Position> {
    private final int line;
    private final int pos;

    private static int column(int charPositionInLine) {
        return charPositionInLine + 1;
    }

    public int getLine() {

        return line;
    }

    public int getPos() {

        return pos;
    }

    public Position(int line, int pos) {
        if (line < 1) {
            throw new IllegalArgumentException("line is 1-based, got " + line);
        }
        if (pos < 1) {
            throw new IllegalArgumentException(
                    "column is 1-based, got "
                            + pos
                            + " — a raw ANTLR charPositionInLine must go through Position.start/stop");
        }
        if (line > Integer.MAX_VALUE / 2) {
            throw new IllegalArgumentException("max line " + line);
        }
        if (pos > Integer.MAX_VALUE / 2) {
            throw new IllegalArgumentException("max positionInLine " + pos);
        }
        this.line = line;
        this.pos = pos;
    }

    @Override
    public int hashCode() {

        return Objects.hash(line, pos);
    }

    @Override
    public boolean equals(Object other) {

        if (other instanceof Position) {
            Position p = (Position) other;
            return line == p.getLine() && pos == p.getPos();
        }
        return false;
    }

    @Override
    public String toString() {
        return line + ":" + pos;
    }

    @Override
    public int compareTo(Position other) {

        if (line != other.line) {
            return Integer.compare(line, other.line);
        } else {
            return Integer.compare(pos, other.pos);
        }
    }

    /** One past the token's last character — exclusive, as an editor's end column is. */
    public static Position stop(Token token) {
        String text = token.getText();
        if (text == null || text.isEmpty()) {
            return new Position(token.getLine(), column(token.getCharPositionInLine()));
        }
        int lastNewline = text.lastIndexOf('\n');
        if (lastNewline < 0) {
            return new Position(
                    token.getLine(), column(token.getCharPositionInLine() + text.length()));
        }
        int newlineCount = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') newlineCount++;
        }
        // A multi-line token ends on a later line, so the column restarts after the last newline.
        return new Position(
                token.getLine() + newlineCount, column(text.length() - lastNewline - 1));
    }

    public static Position start(Token token) {

        return new Position(token.getLine(), column(token.getCharPositionInLine()));
    }
}
