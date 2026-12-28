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
 * Business meaning of a quantity where the unit alone cannot distinguish it: cost, selling price
 * and revenue are all "EUR" - their kind codes differ. The kind's dimension wins over the unit's in
 * the algebra: "unit-price" is MONEY*COUNT^-1 even though its display unit is a plain currency,
 * which is what makes unit_price * quantity come out as MONEY (revenue).
 */
public record QuantityKind(String code, DimVector dim, String defaultUnit) {}
