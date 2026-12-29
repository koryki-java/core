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
package ai.koryki.databases.cases;

import ai.koryki.catalog.types.CoreTypeFamily;
import ai.koryki.catalog.types.TypeDescriptor;
import ai.koryki.jdbc.LocaleFormat;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

public class StableFormat extends LocaleFormat {
    public StableFormat(Locale locale) {
        super(locale);
    }

    @Override
    public String format(Object o, TypeDescriptor type) {

        if (o instanceof Number num) {
            return isFloat(type) ? formatFloat(num) : formatNumber(num);
        }

        if (o instanceof LocalDateTime dt) return dt.format(CANON_DATETIME);
        if (o instanceof LocalDate d) return d.format(CANON_DATE);
        if (o instanceof LocalTime t) return t.format(CANON_TIME);

        if (o instanceof String s) {
            // Golden tolerance for to_text(...) output, whose text differs across dialects:
            //  - numeric-with-fraction: trailing zeros ("1.50" vs "1.5000") and float
            //    precision ("0.1" vs "0.10000001") -> normalize like a Number.
            //  - temporal: fractional seconds ("14:30:45" vs "14:30:45.0000000") and the
            //    date/time separator -> re-format to canonical whole-second ISO.
            // The guards leave integers ("123"), booleans ("1"/"true") and non-numeric,
            // non-temporal text untouched. Test-only blindness (sub-1e-6 / sub-second);
            // never bleed this into LocaleFormat — real query output must not be rounded.
            if (s.indexOf('.') >= 0) {
                BigDecimal bd = tryDecimal(s);
                if (bd != null) {
                    return formatNumber(bd);
                }
            }
            String temporal = tryTemporal(s);
            if (temporal != null) {
                return temporal;
            }
        }

        return super.format(o, type);
    }

    /** Six decimals, then trailing zeros dropped — so an integral value comes out exact. */
    private static boolean isFloat(TypeDescriptor type) {
        return type != null && CoreTypeFamily.FLOAT.equals(type.getTypeFamily());
    }

    /**
     * Six <em>significant</em> digits, not six decimals — the precision a 32-bit float actually
     * carries.
     */
    public static String formatFloat(Number number) {
        BigDecimal bd =
                (number instanceof BigDecimal)
                        ? (BigDecimal) number
                        : new BigDecimal(number.toString());
        bd = bd.round(new java.math.MathContext(6, RoundingMode.HALF_UP)).stripTrailingZeros();
        return (bd.scale() < 0 ? bd.setScale(0) : bd).toPlainString();
    }

    public static String formatNumber(Number number) {

        BigDecimal bd =
                (number instanceof BigDecimal)
                        ? (BigDecimal) number
                        : new BigDecimal(number.toString());
        bd = bd.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        return (bd.scale() < 0 ? bd.setScale(0) : bd).toPlainString();
    }

    private static BigDecimal tryDecimal(String s) {
        try {
            return new BigDecimal(s.trim());
        } catch (NumberFormatException notADecimal) {
            return null;
        }
    }

    private static final DateTimeFormatter CANON_DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter CANON_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter CANON_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static String tryTemporal(String s) {
        s = s.trim();
        try {
            return LocalDateTime.parse(s.replace(' ', 'T')).format(CANON_DATETIME);
        } catch (DateTimeParseException notDateTime) {
            // fall through
        }
        try {
            return LocalTime.parse(s).format(CANON_TIME);
        } catch (DateTimeParseException notTime) {
            // fall through
        }
        try {
            return LocalDate.parse(s).format(CANON_DATE);
        } catch (DateTimeParseException notDate) {
            return null;
        }
    }
}
