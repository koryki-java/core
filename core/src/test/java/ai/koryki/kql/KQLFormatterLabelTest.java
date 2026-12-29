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
package ai.koryki.kql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.IQLSerializer;
import ai.koryki.iql.LinkResolver;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A {@code FETCH} label must survive being written back out. */
public class KQLFormatterLabelTest {

    private static LinkResolver resolver;

    @BeforeAll
    public static void readNorthwindDB() {
        resolver = NorthwindService.resolver();
    }

    private static String reformat(String kql) {
        KQLTranspiler t = KQLTranspiler.builder(kql, resolver).build();
        return new KQLFormatter(t.getCtx(), t.getDescription()).format();
    }

    @Test
    void aLabelSurvivesTheKqlRoundTrip() {
        String kql = "FIND orders o\nFETCH o.freight cost \"Shipping cost\"";
        assertTrue(
                reformat(kql).contains("\"Shipping cost\""),
                () -> "the label was dropped:\n" + reformat(kql));
    }

    @Test
    void reformattingIsStable() {
        String once = reformat("FIND orders o\nFETCH o.freight cost \"Shipping cost\"");
        assertEquals(once, reformat(once));
    }

    @Test
    void aLabelSurvivesNextToASortDirection() {
        String out = reformat("FIND orders o\nFETCH o.freight cost \"Shipping cost\" DESC");
        assertTrue(out.contains("\"Shipping cost\""), () -> out);
        assertTrue(out.contains("DESC"), () -> out);
    }

    /** A label may contain a quote, and the reader must not see the escape that carried it. */
    @Test
    void anEscapedQuoteInALabelIsUnescapedForTheReaderAndReescapedForTheSource() {
        String kql = "FIND orders o\nFETCH o.freight cost \"The \\\"best\\\" seller\"";
        KQLTranspiler t = KQLTranspiler.builder(kql, resolver).build();

        // THE assertion. The serialised forms below look identical before and after the fix -
        // an escape that is never removed and never added round-trips just as well as one that is
        // removed and put back. What tells them apart is the value in between, which is the one a
        // column heading is drawn from.
        assertEquals(
                "The \"best\" seller",
                t.getQuery().getSet().getSelect().getStart().getOut().get(0).getLabel());
        assertTrue(
                new IQLSerializer(t.getQuery()).toString().contains("\"The \\\"best\\\" seller\""),
                () -> "IQL lost the escape:\n" + new IQLSerializer(t.getQuery()));
        assertTrue(
                reformat(kql).contains("\"The \\\"best\\\" seller\""),
                () -> "KQL lost the escape:\n" + reformat(kql));

        assertEquals(reformat(kql), reformat(reformat(kql)));
    }

    @Test
    void bothSerialisersKeepIt() {
        KQLTranspiler t =
                KQLTranspiler.builder(
                                "FIND orders o\nFETCH o.freight cost \"Shipping cost\"", resolver)
                        .build();
        assertTrue(
                new IQLSerializer(t.getQuery()).toString().contains("\"Shipping cost\""),
                "IQL already kept it");
        assertTrue(
                new KQLFormatter(t.getCtx(), t.getDescription())
                        .format()
                        .contains("\"Shipping cost\""),
                "KQL must keep it too");
    }
}
