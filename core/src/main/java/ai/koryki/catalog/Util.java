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
package ai.koryki.catalog;

import ai.koryki.antlr.KorykiaiException;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class Util {

    /** How JSON is written: no property whose value is {@code null}. */
    private static final ObjectMapper JSON =
            JsonMapper.builder()
                    .addModule(new SchemaModule())
                    .changeDefaultPropertyInclusion(
                            inclusion -> inclusion.withValueInclusion(JsonInclude.Include.NON_NULL))
                    .build();

    public static final String NL = ai.koryki.antlr.Text.NL;

    public static void text(Object text, File out) {
        text(text, out, StandardCharsets.UTF_8);
    }

    /** Writes through a temporary file in the target directory and then renames it. */
    public static void text(Object text, File out, Charset cs) {

        if (out.getParentFile() != null && !out.getParentFile().exists()) {
            out.getParentFile().mkdirs();
        }
        Path target = out.toPath();
        Path dir = target.getParent() != null ? target.getParent() : Path.of(".");
        Path tmp = null;
        try {
            tmp = Files.createTempFile(dir, out.getName(), ".tmp");
            try (Writer w = new OutputStreamWriter(Files.newOutputStream(tmp), cs)) {
                w.write(String.valueOf(text));
            }
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
        } catch (IOException e) {
            throw new KorykiaiException(e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // The real failure is already on its way; a leftover in the target directory
                    // must not obscure it.
                }
            }
        }
    }

    public static void write(Object value, File out) {
        write(value, out, StandardCharsets.UTF_8);
    }

    public static void write(Object value, File out, Charset cs) {
        // Jackson 3 throws unchecked JacksonException; text() wraps its own IO errors
        String json = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value);

        text(json, out, cs);
    }
}
