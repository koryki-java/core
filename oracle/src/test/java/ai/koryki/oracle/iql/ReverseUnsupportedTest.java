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
package ai.koryki.oracle.iql;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.koryki.databases.northwind.duckdb.NorthwindService;
import ai.koryki.iql.validate.Violation;
import ai.koryki.kql.KQLTranspiler;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Oracle's REVERSE reverses <em>bytes</em>, not characters. Measured against the live database,
 * {@code reverse('Königlich')} comes back as corrupted text where every other supported engine
 * returns {@code hcilginöK} — with no error and no warning.
 */
public class ReverseUnsupportedTest {

    @Test
    public void reverseIsRefusedOnOracle() throws IOException {
        List<Violation> violations =
                KQLTranspiler.builder(
                                new ByteArrayInputStream(
                                        """
                FIND customers c
                FETCH reverse(c.company_name) reversed
                """
                                                .getBytes(StandardCharsets.UTF_8)),
                                NorthwindService.resolver())
                        .functions(OracleDialect.INSTANCE.getFunctionRenderer())
                        .build()
                        .violations();

        assertFalse(violations.isEmpty(), "reverse should be refused on Oracle");
        assertTrue(
                violations.stream().anyMatch(Violation::isUnsupported),
                "refusal must carry the UNSUPPORTED category, which is what the test harnesses "
                        + "skip on: "
                        + violations);
    }

    @Test
    public void upperIsStillAccepted() throws IOException {
        assertTrue(
                KQLTranspiler.builder(
                                new ByteArrayInputStream(
                                        """
                FIND customers c
                FETCH upper(c.company_name) shout
                """
                                                .getBytes(StandardCharsets.UTF_8)),
                                NorthwindService.resolver())
                        .functions(OracleDialect.INSTANCE.getFunctionRenderer())
                        .build()
                        .violations()
                        .isEmpty());
    }
}
