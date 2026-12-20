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
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.validate.Violation;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * An alias bound inside {@code FILTER EXISTS (...)} ends at its closing parenthesis. Fetching or
 * counting it afterwards used to crash the rules with a NullPointerException ({@code
 * Source.getOut()} on a null table), which a validateKQL caller received as its only hint. It is a
 * violation now, and one that says why.
 */
public class ExistsAliasScopeTest {

    private static LinkResolver resolver;

    @BeforeAll
    public static void readNorthwindDB() throws IOException {
        resolver = NorthwindService.resolver();
    }

    @Test
    void anAliasOfAnExistsIsNotCountableInFetch() {
        assertOnlyInsideExists(
                "FIND suppliers s FILTER EXISTS (s products p)"
                        + " FETCH s.company_name supplier, count(p) product_count LIMIT 1000",
                "p");
    }

    @Test
    void anAliasOfAnExistsOverASelfLinkIsNotCountableInFetch() {
        assertOnlyInsideExists(
                "FIND employees e FILTER EXISTS (e employees m VIA reports_to)"
                        + " FETCH e.last_name name, count(m) DESC LIMIT 10",
                "m");
    }

    @Test
    void anAliasOfAnExistsIsNotFetchableAsAField() {
        assertOnlyInsideExists(
                "FIND suppliers s FILTER EXISTS (s products p)"
                        + " FETCH s.company_name, p.product_name",
                "p");
    }

    /** The same crash, without an EXISTS: any alias FETCH cannot resolve. */
    @Test
    void anUnknownAliasInFetchIsAViolation() {
        List<Violation> v =
                new KQLTranspiler("FIND orders o FETCH x.order_id", resolver).violations();
        assertEquals(1, v.size(), v.toString());
        assertTrue(v.get(0).getMessage().contains("unknown alias x"), v.toString());

        v = new KQLTranspiler("FIND orders o FETCH count(x)", resolver).violations();
        assertEquals(1, v.size(), v.toString());
        assertTrue(v.get(0).getMessage().contains("unknown alias x"), v.toString());
    }

    /**
     * Next to an aggregate, GroupRule copies p.product_name into GROUP: one mistake, written once,
     * is one violation -- the field and the counted entity, two in all.
     */
    @Test
    void aFieldCopiedIntoGroupIsReportedOnce() {
        List<Violation> v =
                new KQLTranspiler(
                                "FIND suppliers s FILTER EXISTS (s products p)"
                                        + " FETCH s.company_name, p.product_name, count(p)",
                                resolver)
                        .violations();
        assertEquals(2, v.size(), v.toString());
        assertTrue(
                v.stream()
                        .allMatch(x -> x.getMessage().contains("p is defined only inside EXISTS")),
                v.toString());
        assertEquals(2, v.stream().map(Violation::getRange).distinct().count(), v.toString());

        v = new KQLTranspiler("FIND orders o FETCH x.order_id, count(x)", resolver).violations();
        assertEquals(2, v.size(), v.toString());
        assertTrue(
                v.stream().allMatch(x -> x.getMessage().contains("unknown alias x")), v.toString());
        assertEquals(2, v.stream().map(Violation::getRange).distinct().count(), v.toString());
    }

    private static void assertOnlyInsideExists(String kql, String alias) {
        List<Violation> v = new KQLTranspiler(kql, resolver).violations();
        assertEquals(1, v.size(), v.toString());
        String message = v.get(0).getMessage();
        assertTrue(message.contains(alias + " is defined only inside EXISTS"), message);
        assertTrue(message.contains("link it in FIND"), message);
        assertTrue(v.get(0).getRange() != null, "the violation points at the written text");
    }
}
