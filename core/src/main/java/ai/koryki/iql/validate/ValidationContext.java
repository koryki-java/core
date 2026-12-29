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

import ai.koryki.iql.IQLVisibilityContext;
import ai.koryki.iql.LinkResolver;
import ai.koryki.iql.functions.FunctionCatalog;
import java.util.Map;
import org.antlr.v4.runtime.RuleContext;

/**
 * What a validator needs to judge a query — handed to {@code SqlDialect#validators} so a dialect's
 * own checks stand on the same footing as the core ones.
 */
public record ValidationContext(
        Map<Object, RuleContext> iqlToContext,
        LinkResolver resolver,
        IQLVisibilityContext visibility,
        FunctionCatalog functions) {}
