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
import java.math.BigDecimal;
import java.math.BigInteger;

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
