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
 * What the values of a column measure: display unit, business kind and dimension. The combinators
 * follow the calculus of quantities and never throw. What cannot be derived is {@link #UNKNOWN},
 * because a description must never break a query.
 *
 * <p>A quantity without a {@link #unit} is one of two things, and {@link #mixedUnits} tells them
 * apart. Either nobody stated the unit, or the values are made of several that do not go together,
 * like euros and dollars, and no unit is right. The second stays that way through any further
 * calculation.
 *
 * @param unit the unit of every value; null when none is stated or several are mixed
 * @param mixedUnits whether the values are made of units that do not go together
 * @param kind the business meaning; null when the dimension has no name
 * @param dim the dimension; empty for a ratio
 * @param known separates "nothing stated anywhere" from a dimension that is known to be empty
 */
public record Quantity(
        Unit unit, boolean mixedUnits, QuantityKind kind, DimVector dim, boolean known) {

    /** Nothing known about the column: no declaration, or no way to derive it. */
    public static final Quantity UNKNOWN = new Quantity(null, false, null, DimVector.NONE, false);

    /** Bare literals and derived ratios: the dimension is empty, but that is known. */
    public static final Quantity DIMENSIONLESS =
            new Quantity(null, false, null, DimVector.NONE, true);

    /** Result of count(...): dimension COUNT, unit "1". */
    public static final Quantity COUNT = UnitRegistry.quantity("1", "count");

    public Quantity {
        if (mixedUnits && unit != null) {
            throw new IllegalArgumentException("mixed units have no unit: " + unit.code());
        }
    }

    /** multiply: exponents add; a countish factor keeps the other side's display unit. */
    public Quantity times(Quantity other) {
        if (!known || !other.known) {
            return UNKNOWN;
        }
        Unit u = countish(other.dim) ? unit : countish(dim) ? other.unit : null;
        return derived(dim.times(other.dim), u, mixes(other));
    }

    /** divide: exponents subtract; same dimensions cancel to a ratio. */
    public Quantity dividedBy(Quantity other) {
        if (!known || !other.known) {
            return UNKNOWN;
        }
        Unit u = countish(other.dim) ? unit : null;
        return derived(dim.dividedBy(other.dim), u, mixes(other));
    }

    /**
     * add/subtract: requires equal dimensions and preserves them (revenue - cost = profit). A unit
     * only one side states stands for both.
     */
    public Quantity plus(Quantity other) {
        if (!known || !other.known || !dim.equals(other.dim)) {
            return UNKNOWN;
        }
        return derived(dim, unit != null ? unit : other.unit, mixes(other));
    }

    /**
     * Whether the values of the two can be compared as numbers, on one axis for example: the same
     * dimension in the same unit. Euros and dollars cannot, nor can a percentage and a share, and
     * nothing can that is mixed or unknown. Two quantities that both state no unit can: nothing
     * says that they differ.
     */
    public boolean comparableWith(Quantity other) {
        return known
                && other.known
                && !mixedUnits
                && !other.mixedUnits
                && dim.equals(other.dim)
                && (unit == null
                        ? other.unit == null
                        : other.unit != null && unit.code().equals(other.unit.code()));
    }

    /** The unit as a title shows it, such as "€"; null when there is nothing to show. */
    public String symbol() {
        return unit != null && !unit.symbol().isEmpty() ? unit.symbol() : null;
    }

    /** Whether a calculation with the other leaves several units of one dimension in the values. */
    private boolean mixes(Quantity other) {
        return mixedUnits
                || other.mixedUnits
                || unit != null
                        && other.unit != null
                        && unit.dim().equals(other.unit.dim())
                        && !unit.code().equals(other.unit.code());
    }

    private static Quantity derived(DimVector dim, Unit unit, boolean mixed) {
        QuantityKind k = UnitRegistry.kindByDim(dim).orElse(null);
        return new Quantity(mixed ? null : unit, mixed, k, dim, true);
    }

    private static boolean countish(DimVector d) {
        return d.isDimensionless() || d.equals(DimVector.of(BaseDim.COUNT));
    }
}
