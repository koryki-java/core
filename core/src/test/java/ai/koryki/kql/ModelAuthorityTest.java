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
import ai.koryki.iql.DuckdbBaseDialect;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.functions.FunctionRenderer;
import ai.koryki.iql.validate.Violation;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** model.json is the language, and a rejected name says what to write instead. */
public class ModelAuthorityTest {

    private static final FunctionRenderer FUNCTIONS =
            DuckdbBaseDialect.INSTANCE.getFunctionRenderer();

    private static LinkResolver en;
    private static LinkResolver de;

    @BeforeAll
    public static void readNorthwindDB() throws IOException {
        en = NorthwindService.resolver(Locale.ENGLISH);
        de = NorthwindService.resolver(Locale.GERMAN);
    }

    /**
     * {@code employee_id} is a real column of the orders table and deliberately not an attribute of
     * the orders entity — it is reached through the same_employee link. Before, this validated.
     */
    @Test
    void aPhysicalColumnTheModelDoesNotExposeIsAnError() {
        List<Violation> v = errors("FIND orders o FETCH o.employee_id", en);
        assertEquals(1, v.size(), () -> "expected exactly one violation: " + v);
        assertEquals(Violation.UNKNOWN_COLUMN, v.getFirst().getCategory());
        assertTrue(
                v.getFirst().getMessage().startsWith("unknown column 'employee_id' on orders"),
                () -> v.getFirst().getMessage());
    }

    @Test
    void anAttributeTheModelExposesStillValidates() {
        assertEquals(
                List.of(), errors("FIND orders o FETCH o.order_id, o.freight, o.customer_id", en));
    }

    @Test
    void aMisspeltColumnIsToldWhichAttributeWasMeant() {
        List<Violation> v = errors("FIND customers c FETCH c.company_nmae", en);
        assertEquals(1, v.size(), v::toString);
        assertEquals(List.of("company_name"), v.getFirst().getDidYouMean());
        assertEquals(
                "unknown column 'company_nmae' on customers — did you mean 'company_name'?",
                v.getFirst().getMessage());
    }

    /**
     * Writing a name in another convention is still an error — it just says which spelling wins.
     */
    @Test
    void aDifferentSpellingConventionIsAnErrorWithTheModelSpelling() {
        List<Violation> v = errors("FIND orders o FETCH o.orderid", en);
        assertEquals(1, v.size(), v::toString);
        assertEquals(List.of("order_id"), v.getFirst().getDidYouMean());
        assertEquals(
                "unknown column 'orderid' on orders — did you mean 'order_id'?",
                v.getFirst().getMessage());
    }

    /**
     * The other door into db.json's vocabulary: an attribute's physical {@code column} override.
     * Every attribute of the German model declares one, so this is where it would show.
     */
    @Test
    void theGermanModelRejectsTheEnglishColumnSpelling() {
        List<Violation> v = errors("FIND bestellungen o FETCH o.order_id", de);
        assertEquals(1, v.size(), v::toString);
        assertEquals(Violation.UNKNOWN_COLUMN, v.getFirst().getCategory());
        assertEquals(List.of("bestell_id"), v.getFirst().getDidYouMean());

        assertEquals(List.of(), errors("FIND bestellungen o FETCH o.bestell_id", de));
    }

    @Test
    void anUnknownSourceNamesItselfAndSuggests() {
        List<Violation> v = errors("FIND custmers c FETCH c.company_name", en);
        Violation source =
                v.stream()
                        .filter(x -> x.getMessage().startsWith("invalid source"))
                        .findFirst()
                        .orElseThrow(() -> new AssertionError(v.toString()));
        assertEquals("invalid source 'custmers' — did you mean 'customers'?", source.getMessage());
    }

    @Test
    void anExplicitJoinColumnMustAlsoBeAModelAttribute() {
        List<Violation> v =
                errors(
                        "FIND orders o, o [employee_id = employee_id] employees e FETCH o.order_id",
                        en);
        assertTrue(
                v.stream()
                        .anyMatch(
                                x ->
                                        Violation.UNKNOWN_COLUMN.equals(x.getCategory())
                                                && x.getMessage().contains("employee_id")),
                () -> "the hidden foreign key must be rejected here too: " + v);
    }

    @Test
    void aMisspeltFunctionIsToldWhichCallWasMeant() {
        List<Violation> v = warnings("FIND orders o FETCH upperr(o.ship_city)", en);
        assertEquals(1, v.size(), v::toString);
        assertEquals(List.of("upper"), v.getFirst().getDidYouMean());
        assertTrue(
                v.getFirst().getMessage().startsWith("'upperr' is not a KQL function"),
                () -> v.getFirst().getMessage());
        assertTrue(
                v.getFirst().getMessage().endsWith("— did you mean 'upper'?"),
                () -> v.getFirst().getMessage());
    }

    private static List<Violation> warnings(String kql, LinkResolver resolver) {
        return KQLTranspiler.builder(kql, resolver).functions(FUNCTIONS).build().warnings();
    }

    private static List<Violation> errors(String kql, LinkResolver resolver) {
        return KQLTranspiler.builder(kql, resolver).functions(FUNCTIONS).build().errors();
    }
}
