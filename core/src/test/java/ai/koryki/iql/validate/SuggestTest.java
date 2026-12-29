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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SuggestTest {

    private static final List<String> ORDERS =
            List.of(
                    "order_id",
                    "order_date",
                    "required_date",
                    "shipped_date",
                    "freight",
                    "ship_name",
                    "ship_city",
                    "ship_country");

    /**
     * The reason for Damerau over plain Levenshtein: two adjacent keys struck in the wrong order is
     * one mistake, not two. Plain Levenshtein charges 2 and the name drops past the threshold.
     */
    @Test
    void aTranspositionCostsOneEditNotTwo() {
        assertEquals(1, Suggest.distance("nmae", "name"));
        assertEquals(1, Suggest.distance("oredr_id", "order_id"));
        assertEquals(List.of("order_id"), Suggest.closest("oredr_id", ORDERS));
    }

    @Test
    void theOrdinaryEditsAreUnchanged() {
        assertEquals(0, Suggest.distance("name", "name"));
        assertEquals(1, Suggest.distance("name", "nome"));
        assertEquals(1, Suggest.distance("nae", "name"));
        assertEquals(1, Suggest.distance("namee", "name"));
        assertEquals(4, Suggest.distance("", "name"));
    }

    @Test
    void spellingConventionsCollapseToDistanceZero() {
        for (String written : List.of("orderId", "OrderID", "ORDER_ID", "order-id", "orderid")) {
            assertEquals("orderid", Suggest.normalize(written), written);
            assertEquals(List.of("order_id"), Suggest.closest(written, ORDERS), written);
        }
    }

    /**
     * The defect in the bound this replaces: it floored at two, and no two 2-character strings are
     * more than two edits apart — so every short name matched every other short name.
     */
    @Test
    void aShortNameDoesNotMatchAnUnrelatedShortName() {
        assertEquals(2, Suggest.distance("id", "no"));
        assertEquals(List.of(), Suggest.closest("id", List.of("no", "ok", "up")));
        assertEquals(List.of("no"), Suggest.closest("nx", List.of("no", "ok", "up")));
    }

    @Test
    void anUnrelatedNameSuggestsNothing() {
        assertEquals(List.of(), Suggest.closest("quantity", ORDERS));
        assertEquals(List.of(), Suggest.closest("zzzzzzzz", ORDERS));
    }

    /** Nearest first, ties by name so a golden pinned to the message cannot flicker. */
    @Test
    void suggestionsAreNearestFirstAndCappedAtThree() {
        List<String> many =
                List.of("ship_city", "ship_name", "ship_country", "ship_region", "ship_via");
        List<String> got = Suggest.closest("ship_cty", many);
        assertEquals("ship_city", got.get(0));
        assertTrue(got.size() <= 3, () -> "at most three: " + got);

        assertEquals(
                List.of("aaa_x", "aaa_y"), Suggest.closest("aaa_z", List.of("aaa_y", "aaa_x")));
    }

    @Test
    void nothingToCompareGivesNoSuggestions() {
        assertEquals(List.of(), Suggest.closest(null, ORDERS));
        assertEquals(List.of(), Suggest.closest("  ", ORDERS));
        assertEquals(List.of(), Suggest.closest("___", ORDERS));
        assertEquals(List.of(), Suggest.closest("order_id", null));
        assertEquals(List.of(), Suggest.closest("order_id", List.of()));
    }

    @Test
    void theHintReadsAsASentenceOrIsAbsent() {
        assertEquals("", Suggest.hint(List.of()));
        assertEquals("", Suggest.hint(null));
        assertEquals(" — did you mean 'order_id'?", Suggest.hint(List.of("order_id")));
        assertEquals(" — did you mean 'a' or 'b'?", Suggest.hint(List.of("a", "b")));
        assertEquals(" — did you mean 'a', 'b' or 'c'?", Suggest.hint(List.of("a", "b", "c")));
    }
}
