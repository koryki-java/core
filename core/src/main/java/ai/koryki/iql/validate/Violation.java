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
package ai.koryki.iql.validate;

import ai.koryki.antlr.Message;
import ai.koryki.antlr.Range;
import java.util.List;
import java.util.Locale;

public class Violation {

    /**
     * Category of the violation raised when a dialect declares a function unsupported. Distinct
     * from the general {@code "function"} category because it means "this engine cannot express the
     * query", not "the query is wrong" — the query may be perfectly valid elsewhere.
     */
    public static final String UNSUPPORTED = "unsupported";

    /** Category of the violation raised when a field names a column the schema does not have. */
    public static final String UNKNOWN_COLUMN = "schema.unknown-column";

    /** Whether a violation makes the query invalid. */
    public enum Severity {
        ERROR,
        WARNING
    }

    private final String category;
    private final Severity severity;
    private Message message;
    private Object iql;
    private Range range;
    private Range related;

    private List<String> didYouMean = List.of();

    public Violation(String category, Object iql, Range range, String message) {
        this(category, iql, range, message, null);
    }

    public Violation(String category, Object iql, Range range, String message, Range related) {
        this(category, Severity.ERROR, iql, range, message, related);
    }

    public Violation(String category, Object iql, Range range, Message text) {
        this(category, iql, range, text, null);
    }

    public Violation(String category, Object iql, Range range, Message text, Range related) {
        this(category, Severity.ERROR, iql, range, text, related);
    }

    public static Violation warning(String category, Object iql, Range range, Message text) {
        return new Violation(category, Severity.WARNING, iql, range, text, null);
    }

    public Violation(
            String category,
            Severity severity,
            Object iql,
            Range range,
            String message,
            Range related) {
        this(category, severity, iql, range, Message.plain(message), related);
    }

    public Violation(
            String category,
            Severity severity,
            Object iql,
            Range range,
            Message message,
            Range related) {
        this.category = category;
        this.severity = severity;
        this.iql = iql;
        this.range = range;
        this.related = related;
        this.message = message;
    }

    public Severity getSeverity() {
        return severity;
    }

    public boolean isError() {
        return severity == Severity.ERROR;
    }

    public Object getIql() {
        return iql;
    }

    public void setIql(Object iql) {
        this.iql = iql;
    }

    public Range getRange() {
        return range;
    }

    public void setRange(Range range) {
        this.range = range;
    }

    public Range getRelated() {
        return related;
    }

    public void setRelated(Range related) {
        this.related = related;
    }

    public String getMessage() {
        return message.toString();
    }

    public String getMessage(Locale locale) {
        return message.in(locale);
    }

    public Message getText() {
        return message;
    }

    public void setMessage(String message) {
        this.message = Message.plain(message);
    }

    @Override
    public String toString() {
        return (severity == Severity.ERROR ? "" : severity.name().toLowerCase() + " ")
                + category
                + ": "
                + iql.getClass().getSimpleName()
                + " ["
                + range
                + "]: "
                + getMessage()
                + (related != null ? " related [" + related + "]" : "");
    }

    public boolean isUnsupported() {
        return UNSUPPORTED.equals(category) && isError();
    }

    public boolean isUnknownColumn() {
        return UNKNOWN_COLUMN.equals(category) && isError();
    }

    /**
     * Whether this error says "this engine cannot run the query" rather than "the query is wrong" —
     * an unsupported function or construct, or a column this dialect's schema does not declare.
     *
     * <p>The two are one question for a caller deciding whether to skip a shared fixture, and
     * asking them separately is a trap: a fixture can hit both at once, and then neither "are they
     * all unsupported?" nor "are they all unknown columns?" is true, so it fails instead of
     * skipping.
     */
    public boolean isDialectLimitation() {
        return isUnsupported() || isUnknownColumn();
    }

    public String getCategory() {
        return category;
    }

    public List<String> getDidYouMean() {
        return didYouMean;
    }

    public Violation suggesting(List<String> names) {
        if (names == null || names.isEmpty()) {
            return this;
        }
        this.didYouMean = List.copyOf(names);
        this.message = Message.join(message, Suggest.text(this.didYouMean));
        return this;
    }
}
