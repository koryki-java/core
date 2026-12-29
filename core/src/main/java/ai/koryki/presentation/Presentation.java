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
package ai.koryki.presentation;

import java.util.Locale;

/**
 * How a column's values should read — the presentation hint {@code TypeDescriptor} deliberately
 * does not carry.
 */
public interface Presentation {

    /**
     * The serialised form, and the registry key: {@code "DECIMALS:2"}, {@code "SIGNIFICANT:4"}.
     * {@link PresentationRegistry#ofNullable(String)} must return an equal instance for it.
     */
    String name();

    /**
     * Renders the value, or {@code null} when this presentation has nothing to say about it — a
     * decimal rule meeting a text value, say. The caller then falls back to its own rendering, so
     * "not applicable" never turns into a wrong answer or an exception.
     *
     * @param locale presentation locale; {@code null} means canonical, locale-independent output,
     *     the deterministic mode golden tests rely on
     */
    String render(Object value, Locale locale);
}
