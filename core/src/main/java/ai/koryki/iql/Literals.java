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

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.antlr.Message;
import ai.koryki.antlr.Position;
import ai.koryki.antlr.Range;
import ai.koryki.antlr.RangeException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.DateTimeException;
import java.util.function.Function;
import org.antlr.v4.runtime.Token;

public final class Literals {

    private Literals() {}

    /**
     * The SQL string literal for a KQL/IQL {@code SQ_STRING} token — delimiters included, as the
     * token itself arrives.
     */
    static String text(String token) {
        return "'" + value(token).replace("'", "''") + "'";
    }

    static String value(String token) {
        // The lexer cannot produce a token without both delimiters, so this is total.
        String body = token.substring(1, token.length() - 1);
        return body.replace("\\'", "'");
    }

    static String quote(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    /**
     * What a token stands for; one that has no value, or too large a one, is refused where it is.
     */
    public static <T> T read(Token token, Function<String, T> parse) {
        String text = token.getText();
        try {
            return parse.apply(text);
        } catch (NumberFormatException e) {
            throw refused(token, Message.of("number.too-large", text, Integer.MAX_VALUE), e);
        } catch (DateTimeException e) {
            throw refused(token, Message.of("temporal.invalid", text), e);
        }
    }

    public static int integer(Token token) {
        return read(token, Integer::parseInt);
    }

    private static RangeException refused(Token token, Message text, Exception cause) {
        Position at = Position.start(token);
        return new RangeException(new Range(at, at), text, cause);
    }

    /**
     * Canonical text form of a numeric literal: integers verbatim, decimals with trailing zeros
     * dropped (0.0 → 0) but full precision kept. Used by both {@code SqlSelectRenderer} (→ SQL) and
     * {@code IQLSerializer} (→ IQL) and by whoever writes KQL; the surrounding quoting/typing
     * differs, this core does not.
     */
    public static String number(Number n) {
        if (n instanceof BigInteger bigInteger) {
            return bigInteger.toString();
        } else if (n instanceof BigDecimal bigDecimal) {
            return bigDecimal.stripTrailingZeros().toPlainString();
        } else {
            throw new KorykiaiException("unsupported number type: " + n.getClass());
        }
    }
}
