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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

public class QuantityTest {

    private static final Quantity UNIT_PRICE = UnitRegistry.quantity("USD", "unit-price");
    private static final Quantity COUNT = UnitRegistry.quantity("1", "count");
    private static final Quantity MONEY_USD = UnitRegistry.quantity("USD", "money");
    private static final Quantity MONEY_EUR = UnitRegistry.quantity("EUR", "money");
    private static final Quantity RATIO = UnitRegistry.quantity("%", "ratio");
    private static final Quantity MASS = UnitRegistry.quantity("kg", "mass");
    private static final Quantity LENGTH_M = UnitRegistry.quantity("m", "length");
    private static final Quantity LENGTH_KM = UnitRegistry.quantity("km", "length");

    @Test
    public void revenueFromPriceTimesQuantity() {
        // unit_price * quantity * (1 - discount) -> money, keeping the currency
        Quantity revenue = UNIT_PRICE.times(COUNT).times(Quantity.DIMENSIONLESS.plus(RATIO));
        assertTrue(revenue.known());
        assertEquals(DimVector.of(BaseDim.MONEY), revenue.dim());
        assertEquals("$", revenue.symbol());
        assertEquals("money", revenue.kind().code());
    }

    @Test
    public void profitFromRevenueMinusCost() {
        // revenue - cost = profit: money - money stays money
        Quantity profit = MONEY_USD.plus(MONEY_USD);
        assertEquals(DimVector.of(BaseDim.MONEY), profit.dim());
        assertEquals("$", profit.symbol());
    }

    @Test
    public void marginFromMoneyDividedByMoney() {
        Quantity margin = MONEY_USD.dividedBy(MONEY_USD);
        assertTrue(margin.known());
        assertTrue(margin.dim().isDimensionless());
        assertEquals("ratio", margin.kind().code());
        assertNull(margin.symbol());
    }

    @Test
    public void mixedDimensionSumDegradesToUnknown() {
        assertFalse(MONEY_USD.plus(MASS).known());
        assertSame(Quantity.UNKNOWN, MONEY_USD.plus(MASS));
    }

    @Test
    public void mixedCurrenciesKeepDimensionLoseUnit() {
        Quantity q = MONEY_USD.plus(MONEY_EUR);
        assertTrue(q.known());
        assertEquals(DimVector.of(BaseDim.MONEY), q.dim());
        assertNull(q.symbol());
    }

    @Test
    public void unknownIsViral() {
        assertFalse(MONEY_USD.times(Quantity.UNKNOWN).known());
        assertFalse(Quantity.UNKNOWN.dividedBy(COUNT).known());
    }

    @Test
    public void countIsAKnownDimension() {
        assertTrue(Quantity.COUNT.known());
        assertEquals(DimVector.of(BaseDim.COUNT), Quantity.COUNT.dim());
    }

    /** One axis takes one unit: 3 euros are not less than 10 yen. */
    @Test
    public void onlyTheSameUnitIsComparable() {
        assertTrue(MONEY_USD.comparableWith(MONEY_USD));
        assertFalse(MONEY_USD.comparableWith(MONEY_EUR));
        assertFalse(MONEY_USD.comparableWith(MASS));
        assertFalse(LENGTH_M.comparableWith(LENGTH_KM));
        assertFalse(RATIO.comparableWith(Quantity.DIMENSIONLESS), "15 % and 0.15");
        assertFalse(MONEY_USD.comparableWith(UNIT_PRICE), "an amount and a price");
    }

    @Test
    public void withoutAUnitOnlyTheDimensionDecides() {
        Quantity money = UnitRegistry.quantity(null, "money");
        assertTrue(money.comparableWith(money));
        assertFalse(money.comparableWith(MONEY_EUR));
        assertFalse(money.comparableWith(Quantity.DIMENSIONLESS));
    }

    @Test
    public void theUnknownIsComparableWithNothing() {
        assertFalse(MONEY_USD.comparableWith(Quantity.UNKNOWN));
        assertFalse(Quantity.UNKNOWN.comparableWith(MONEY_USD));
        assertFalse(Quantity.UNKNOWN.comparableWith(Quantity.UNKNOWN));
    }

    /** Once mixed, a further euro does not make euros of it. */
    @Test
    public void mixedUnitsStayMixed() {
        Quantity mixed = MONEY_EUR.plus(MONEY_USD);
        assertTrue(mixed.mixedUnits());
        for (Quantity q :
                List.of(
                        mixed.plus(MONEY_EUR),
                        MONEY_EUR.plus(mixed),
                        mixed.times(COUNT),
                        mixed.dividedBy(COUNT),
                        mixed.dividedBy(MONEY_EUR))) {
            assertTrue(q.known());
            assertTrue(q.mixedUnits());
            assertNull(q.symbol());
            assertFalse(q.comparableWith(q));
        }
    }

    /** Metres by kilometres is a number without a dimension, and no share either. */
    @Test
    public void aRatioOfTwoUnitsIsMixed() {
        assertTrue(LENGTH_M.dividedBy(LENGTH_KM).mixedUnits());
        assertFalse(LENGTH_M.dividedBy(LENGTH_M).mixedUnits());
        assertFalse(LENGTH_KM.dividedBy(UnitRegistry.quantity("h", "duration")).mixedUnits());
    }

    @Test
    public void aUnitNobodyStatedIsNotMixed() {
        Quantity money = UnitRegistry.quantity(null, "money");
        assertNull(money.unit());
        assertFalse(money.mixedUnits());
        assertEquals("€", money.plus(MONEY_EUR).symbol());
    }

    @Test
    public void aUnitAloneHasTheKindOfItsDimension() {
        assertEquals("money", UnitRegistry.quantity("EUR", null).kind().code());
        assertEquals("length", UnitRegistry.quantity("km", null).kind().code());
        assertEquals("km", UnitRegistry.quantity("km", null).unit().code());
    }

    /** The default unit is for a kind that states none, not for one whose unit nobody knows. */
    @Test
    public void anUnknownUnitIsNotReplaced() {
        assertEquals("m", UnitRegistry.quantity(null, "length").unit().code());
        assertNull(UnitRegistry.quantity("furlong", "length").unit());
        assertSame(Quantity.UNKNOWN, UnitRegistry.quantity("furlong", null));
    }

    @Test
    public void mixedUnitsHaveNoUnit() {
        Unit euro = MONEY_EUR.unit();
        assertThrows(
                IllegalArgumentException.class,
                () -> new Quantity(euro, true, null, euro.dim(), true));
    }

    @Test
    public void speedFromDistanceOverDuration() {
        Quantity distance = UnitRegistry.quantity("km", "length");
        Quantity duration = UnitRegistry.quantity("h", "duration");
        Quantity speed = distance.dividedBy(duration);
        assertTrue(speed.known());
        assertEquals("speed", speed.kind().code());
    }
}
