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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Reads the KQL grammar as a classpath resource and assembles it into one document. */
public final class KQLGrammar {

    private static final String PACKAGE_PATH = "/ai/koryki/kql/";

    /**
     * Every file the grammar may consist of, in reading order. Absent ones are skipped — that is
     * the mechanism serving both artifacts without a case distinction.
     *
     * <p>When a file is added in the grammar projects it has to be entered here. So that this is
     * not silently forgotten, {@code KQLGrammarTest} checks this list against the resources
     * actually shipped.
     */
    private static final List<String> FILES =
            List.of("KQLParser", "KQLRules", "KQLViz", "KQLLexer", "KQLTokens", "KQLVizLexer");

    /**
     * The Apache header every file repeats — ~1 kB of prompt per file, saying nothing about KQL.
     */
    private static final Pattern LICENSE_HEADER =
            Pattern.compile("\\A\\s*/\\*.*?\\*/\\s*", Pattern.DOTALL);

    private static volatile String definition;

    private KQLGrammar() {}

    public static String definition() {
        String local = definition;
        if (local == null) {
            synchronized (KQLGrammar.class) {
                local = definition;
                if (local == null) {
                    local = assemble();
                    definition = local;
                }
            }
        }
        return local;
    }

    public static List<String> files() {

        List<String> found = new ArrayList<>();
        for (String name : FILES) {
            if (KQLGrammar.class.getResource(PACKAGE_PATH + name + ".g4") != null) {
                found.add(name);
            }
        }
        return List.copyOf(found);
    }

    private static String assemble() {

        StringBuilder sb = new StringBuilder();
        for (String name : FILES) {
            String body = read(name);
            if (body != null) {
                sb.append("// ").append(name).append(".g4\n").append(body).append("\n\n");
            }
        }

        if (sb.isEmpty()) {
            throw new IllegalStateException(
                    "no KQL grammar under "
                            + PACKAGE_PATH
                            + " on the classpath — is the koryki-kqlcore or koryki-kqlvisualize jar missing?");
        }
        return sb.toString();
    }

    private static String read(String name) {

        String resource = PACKAGE_PATH + name + ".g4";
        try (InputStream in = KQLGrammar.class.getResourceAsStream(resource)) {
            if (in == null) {
                return null;
            }
            String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return LICENSE_HEADER.matcher(body).replaceFirst("").strip();
        } catch (IOException e) {
            throw new UncheckedIOException("KQL grammar file " + resource + " not readable", e);
        }
    }
}
