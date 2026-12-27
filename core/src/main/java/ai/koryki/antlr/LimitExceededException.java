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

/**
 * A query exceeded a {@link ParserLimits} bound. With {@code abort} the reader throws it; without,
 * the reader stops and reports {@link #getInterval()} as a panic, like any other syntax error.
 */
public class LimitExceededException extends GrammarException {

    private static final long serialVersionUID = 3172480165129463902L;

    private final transient Interval interval;

    public LimitExceededException(Interval interval) {
        super(interval.getLine(), interval.getCol(), interval.getText(), List.of());
        this.interval = interval;
    }

    /** Where the limit was crossed, as a panic interval. */
    public Interval getInterval() {
        return interval;
    }
}
