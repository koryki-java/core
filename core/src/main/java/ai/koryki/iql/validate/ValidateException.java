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

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.antlr.Text;
import java.util.List;
import java.util.stream.Collectors;

public class ValidateException extends KorykiaiException {

    private List<Violation> violations;

    public ValidateException(List<Violation> violations) {
        this.violations = violations;
    }

    public List<Violation> getViolations() {
        return violations;
    }

    /**
     * Whether every error is a limitation of this engine rather than a fault in the query — the
     * question a test harness actually asks before skipping a shared fixture.
     *
     * <p>A construct the dialect cannot express and a column its schema does not have both count,
     * in any mixture: a fixture can hit both kinds at once (a duration this engine has no type for,
     * read from a column its schema does not declare).
     */
    public boolean isOnlyDialectLimitation() {
        List<Violation> errors = violations.stream().filter(Violation::isError).toList();
        return !errors.isEmpty() && errors.stream().allMatch(Violation::isDialectLimitation);
    }

    /** What each violation says, one on a line; their places are in {@link #getViolations()}. */
    @Override
    public ai.koryki.antlr.Message getText() {
        List<Object> lines = new java.util.ArrayList<>();
        for (Violation v : violations) {
            if (!lines.isEmpty()) {
                lines.add(Text.NL);
            }
            lines.add(v.getText());
        }
        return ai.koryki.antlr.Message.join(lines.toArray());
    }

    @Override
    public String getMessage() {
        return violations.stream().map(v -> v.toString()).collect(Collectors.joining(Text.NL));
    }
}
