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
package ai.koryki.catalog.types;

/**
 * What a language calls the parts of a nested value, for a message that shows a type to a person
 * who writes the names of a model: {@code STRUCT(strasse:TEXT,position:STRUCT(...))} and not the
 * keys of the schema.
 */
public interface PartNames {

    PartNames PLAIN =
            new PartNames() {
                @Override
                public String of(String key) {
                    return key;
                }

                @Override
                public PartNames part(String key) {
                    return this;
                }
            };

    String of(String key);

    PartNames part(String key);
}
