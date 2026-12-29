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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The units and quantity kinds a catalog can name, by the codes of {@code unit} and {@code
 * quantity} of a concept.
 */
public final class UnitRegistry {

    private static final Map<String, Unit> UNITS = new LinkedHashMap<>();
    private static final Map<String, QuantityKind> KINDS = new LinkedHashMap<>();
    private static final Map<DimVector, QuantityKind> KIND_BY_DIM = new LinkedHashMap<>();

    static {
        DimVector money = DimVector.of(BaseDim.MONEY);
        DimVector length = DimVector.of(BaseDim.LENGTH);
        DimVector mass = DimVector.of(BaseDim.MASS);
        DimVector time = DimVector.of(BaseDim.TIME);
        DimVector count = DimVector.of(BaseDim.COUNT);
        DimVector none = DimVector.NONE;

        // Currencies prescribe their own minor units — a property of the currency, not of the
        // column. JPY has none, which is why this is a number per unit and not a constant 2.
        unit("EUR", "€", money, 2);
        unit("USD", "$", money, 2);
        unit("GBP", "£", money, 2);
        unit("CHF", "CHF", money, 2);
        unit("JPY", "¥", money, 0);
        unit("m", "m", length);
        unit("km", "km", length);
        unit("cm", "cm", length);
        unit("mm", "mm", length);
        unit("kg", "kg", mass);
        unit("g", "g", mass);
        unit("t", "t", mass);
        unit("s", "s", time);
        unit("min", "min", time);
        unit("h", "h", time);
        unit("d", "d", time);
        unit("1", "", count);
        unit("%", "%", none);
        unit("°C", "°C", DimVector.of(BaseDim.TEMPERATURE));

        kind("money", money, null);
        kind("unit-price", money.dividedBy(count), null);
        kind("count", count, "1");
        kind("ratio", none, null);
        kind("length", length, "m");
        kind("area", DimVector.of(BaseDim.LENGTH, 2), null);
        kind("volume", DimVector.of(BaseDim.LENGTH, 3), null);
        kind("mass", mass, "kg");
        kind("duration", time, "s");
        kind("speed", length.dividedBy(time), null);
        kind("temperature", DimVector.of(BaseDim.TEMPERATURE), "°C");
        // registered after the canonical kinds: putIfAbsent keeps e.g. money the
        // kindByDim(MONEY) answer - cost only surfaces when annotated on a column
        kind("cost", money, null);
        kind("rate", count.dividedBy(time), null);
        kind("density", mass.dividedBy(DimVector.of(BaseDim.LENGTH, 3)), null);
        kind("pressure", mass.dividedBy(length).dividedBy(time).dividedBy(time), null);
    }

    private static void unit(String code, String symbol, DimVector dim) {
        UNITS.put(code, new Unit(code, symbol, dim));
    }

    /**
     * @param decimals the display precision the unit itself prescribes (currency minor units)
     */
    private static void unit(String code, String symbol, DimVector dim, int decimals) {
        UNITS.put(code, new Unit(code, symbol, dim, decimals));
    }

    private static void kind(String code, DimVector dim, String defaultUnit) {
        QuantityKind k = new QuantityKind(code, dim, defaultUnit);
        KINDS.put(code, k);
        KIND_BY_DIM.putIfAbsent(dim, k);
    }

    private UnitRegistry() {}

    public static Optional<Unit> unit(String code) {
        return Optional.ofNullable(code == null ? null : UNITS.get(code));
    }

    public static Optional<QuantityKind> kind(String code) {
        return Optional.ofNullable(code == null ? null : KINDS.get(code));
    }

    /** Canonical kind for a derived dimension: MONEY -> money, empty -> ratio, ... */
    public static Optional<QuantityKind> kindByDim(DimVector dim) {
        return Optional.ofNullable(KIND_BY_DIM.get(dim));
    }

    /**
     * The quantity a catalog declares by the codes of a unit and a kind, either of which may be
     * null.
     *
     * <p>The kind's dimension wins over the unit's. A unit without a kind has the kind of its
     * dimension, so "EUR" alone is money. A kind without a unit has its default one, but not where
     * a unit is given and nobody knows it: that is a quantity without a unit, and {@link
     * ai.koryki.catalog.UnitAudit} lists it. With neither known the quantity is {@link
     * Quantity#UNKNOWN}.
     */
    public static Quantity quantity(String unitCode, String kindCode) {
        Unit u = unit(unitCode).orElse(null);
        QuantityKind k = kind(kindCode).orElse(null);
        if (k == null && u == null) {
            return Quantity.UNKNOWN;
        }
        DimVector dim = k != null ? k.dim() : u.dim();
        if (k == null) {
            k = kindByDim(dim).orElse(null);
        }
        if (unitCode == null && k != null && k.defaultUnit() != null) {
            u = unit(k.defaultUnit()).orElse(null);
        }
        return new Quantity(u, false, k, dim, true);
    }
}
