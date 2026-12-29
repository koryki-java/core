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
package ai.koryki.quantity;

/**
 * A measurement unit: machine-readable code ("EUR", "kg", "1", "%"), display symbol for axis
 * titles, and the dimension it measures. The count unit "1" has an empty symbol - count axes carry
 * no unit suffix.
 */
public record Unit(String code, String symbol, DimVector dim, int decimals) {

    /**
     * A unit whose display precision is not a property of the unit itself: {@code decimals = -1}.
     */
    public Unit(String code, String symbol, DimVector dim) {
        this(code, symbol, dim, -1);
    }

    /** Whether this unit prescribes how many decimal places its values show — currencies do. */
    public boolean hasDecimals() {
        return decimals >= 0;
    }
}
