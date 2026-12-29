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

import ai.koryki.antlr.Message;
import ai.koryki.antlr.Range;
import ai.koryki.iql.*;
import ai.koryki.iql.query.*;
import java.util.*;
import org.antlr.v4.runtime.RuleContext;

public class SchemaValidator implements Collector<List<Violation>> {

    private final LinkResolver resolver;

    private final List<Violation> violations = new ArrayList<>();
    private final Map<Object, RuleContext> iqlToContext;
    private final Map<String, Select> blockIdToSelectMap = new HashMap<>();
    private final Map<String, Source> blockIdToLeadingSourceMap;
    private Map<String, Source> recursiveAliasToSourceMap;

    /**
     * Alias resolution, scope by scope — the same stack {@code FunctionValidator} keeps.
     *
     * <p>This used to be one flat {@code Map<String, Source>} filled as sources were visited, which
     * is wrong twice over: an alias used in two scopes kept whichever source was seen last, and
     * fields are visited in document order, so a field was resolved before the sources written
     * after it had even been recorded. {@code block_join.iql} is both at once — {@code o} names
     * {@code orders} inside the WITH block and the block {@code ord} outside it, and the outer
     * {@code o.f} is written one line before the {@code JOIN} that binds it. It resolved to {@code
     * orders}.
     *
     * <p>The scope maps come from {@code SelectScopeCollector}, which collects <em>all</em> sources
     * of a Select up front rather than incrementally, and {@link IQLVisibilityContext#child} layers
     * an inner scope over its parent so an inner alias shadows an outer one.
     */
    private final IQLVisibilityContext rootVisibility;

    private final Deque<IQLVisibilityContext> scopes = new ArrayDeque<>();

    public SchemaValidator(
            LinkResolver resolver,
            Map<String, Source> blockIdToLeadingSourceMap,
            Map<Object, RuleContext> iqlToContext,
            IQLVisibilityContext visibility) {
        this.resolver = resolver;
        this.blockIdToLeadingSourceMap = blockIdToLeadingSourceMap;
        this.iqlToContext = iqlToContext;
        this.rootVisibility = visibility;
    }

    @Override
    public List<Violation> collect() {
        return violations;
    }

    @Override
    public boolean visit(Deque<Object> deque, Select select) {
        scopes.push((scopes.isEmpty() ? rootVisibility : scopes.peek()).child(select));
        existsAliases.push(Walker.apply(select, new ExistsAliasCollector()));
        checkJoinColumns(select.getStart(), select.getJoin());
        return true;
    }

    @Override
    public void leave(Select select) {
        if (!scopes.isEmpty()) {
            scopes.pop();
        }
        if (!existsAliases.isEmpty()) {
            existsAliases.pop();
        }
    }

    /**
     * The aliases each enclosing select binds only inside an EXISTS of its filters. Such an alias
     * ends at the closing parenthesis; a model that fetches, counts or orders by it afterwards
     * needs to hear that, not a bare "unknown alias".
     */
    private final Deque<java.util.Set<String>> existsAliases = new ArrayDeque<>();

    /**
     * An entity written as a value, {@code count(p)}: {@code IdentityRule} replaces it by its key
     * and clears the identity, so one still here names no source of its select, or one whose rows
     * have no key.
     */
    @Override
    public boolean visit(Deque<Object> deque, Expression expression) {
        String identity = expression.getIdentity();
        if (identity == null) {
            return true;
        }
        Source source = source(identity);
        if (source == null) {
            reportOnce(unknownAlias(expression, identity));
            return true;
        }
        while (blockIdToLeadingSourceMap.get(source.getName()) != null) {
            source = blockIdToLeadingSourceMap.get(source.getName());
        }
        // an unknown entity is reported at its source
        if (resolver.isEntity(source.getName())) {
            reportOnce(
                    new Violation(
                            IdentityUseValidator.IDENTITY,
                            expression,
                            Range.of(iqlToContext, expression),
                            Message.of("entity.no-key", identity, source.getName())));
        }
        return true;
    }

    /**
     * Adds a violation unless the same one is already there. The rules copy what was written once:
     * GroupRule turns each plain FETCH value next to an aggregate into a GROUP entry, and an
     * ordered FETCH value becomes an ORDER entry. Each copy keeps the text position of the
     * original, so a mistake in it would otherwise be reported once per copy.
     */
    private void reportOnce(Violation v) {
        boolean seen =
                v.getRange() != null
                        && violations.stream()
                                .anyMatch(
                                        o ->
                                                v.getRange().equals(o.getRange())
                                                        && v.getMessage().equals(o.getMessage()));
        if (!seen) {
            violations.add(v);
        }
    }

    private Violation unknownAlias(Object anchor, String alias) {
        Range range = Range.of(iqlToContext, anchor);
        if (!existsAliases.isEmpty() && existsAliases.peek().contains(alias)) {
            return new Violation("schema", anchor, range, Message.of("alias.exists-only", alias));
        }
        return new Violation("schema", anchor, range, Message.of("alias.unknown", alias))
                .suggesting(Suggest.closest(alias, aliases()));
    }

    /** Every alias an EXISTS binds, anywhere below the walked node. */
    private static final class ExistsAliasCollector implements Collector<java.util.Set<String>> {
        private final java.util.Set<String> aliases = new HashSet<>();

        @Override
        public java.util.Set<String> collect() {
            return aliases;
        }

        @Override
        public boolean visit(Deque<Object> deque, Exists exists) {
            add(exists.getStart());
            exists.getJoin().forEach(this::add);
            return true;
        }

        private void add(Join join) {
            add(join.getSource());
            join.getJoin().forEach(this::add);
        }

        private void add(Source source) {
            if (source != null && source.getAlias() != null) {
                aliases.add(source.getAlias());
            }
        }
    }

    /**
     * An EXISTS is a scope too, and not a Select — it carries its own start source and joins, and
     * {@code SelectScopeCollector} files it under its own key. Pushing only Selects left its alias
     * unresolvable inside it, while the enclosing aliases stayed visible through {@link
     * IQLVisibilityContext#child} — which is exactly the correlation an EXISTS relies on.
     */
    @Override
    public boolean visit(Deque<Object> deque, Exists exists) {
        Source left = source(exists.getParent());
        if (exists.getColumns() != null && left != null && exists.getStart() != null) {
            // blocks only: an unknown column of an entity has never been reported here, and a
            // column the model leaves out does work
            checkJoinSideOfBlock(exists, left, exists.getColumns().left());
            checkJoinSideOfBlock(exists, exists.getStart(), exists.getColumns().right());
        }
        scopes.push((scopes.isEmpty() ? rootVisibility : scopes.peek()).child(exists));
        return true;
    }

    @Override
    public void leave(Exists exists) {
        if (!scopes.isEmpty()) {
            scopes.pop();
        }
    }

    /**
     * The columns of an explicitly written join, checked against the entity of their own side.
     *
     * <p>Reported here rather than where the join is resolved, for two reasons. A resolver throws
     * on the first bad column and stops, so a query with several mistakes reveals them one run at a
     * time; collected violations name them all at once. And it happens during validation, alongside
     * every other unknown column, instead of at render time — the author sees one kind of message
     * for one kind of mistake.
     *
     * <p>Walks the chain the way the renderer does: the select's leading source is the left of the
     * first join, and each join's own source is the left of the joins nested under it. A {@code
     * Join} does not carry its left side, so it cannot be checked in isolation.
     *
     * <p>The position is the join clause, not the individual name — the column names are plain
     * strings in the model, with no parse context of their own. Writing a pair the wrong way round
     * surfaces here too, as the column then does not exist on the side it was written for.
     */
    private void checkJoinColumns(Source left, java.util.List<ai.koryki.iql.query.Join> joins) {
        if (left == null || joins == null) {
            return;
        }
        for (ai.koryki.iql.query.Join join : joins) {
            Source right = join.getSource() != null ? join.getSource() : source(join.getRef());
            if (join.getColumns() != null && right != null) {
                checkJoinSide(join, left, join.getColumns().left());
                checkJoinSide(join, right, join.getColumns().right());
            }
            checkJoinColumns(right != null ? right : left, join.getJoin());
        }
    }

    private void checkJoinSide(Object anchor, Source source, java.util.List<String> columns) {
        Optional<ai.koryki.catalog.domain.Entity> entity =
                resolver.getModel().getEntity(source.getName());
        if (entity.isEmpty()) {
            checkJoinSideOfBlock(anchor, source, columns);
            return;
        }
        for (String column : columns) {
            if (attribute(entity.get(), column).isEmpty()) {
                violations.add(
                        new Violation(
                                        Violation.UNKNOWN_COLUMN,
                                        anchor,
                                        Range.of(iqlToContext, anchor),
                                        Message.of("column.unknown", column, source.getName()))
                                .suggesting(columnSuggestions(entity.get(), column)));
            }
        }
    }

    /**
     * A block is joined by the columns it returns, or by one of the entity it leads with, which the
     * rules have made it return by now.
     */
    private void checkJoinSideOfBlock(
            Object anchor, Source source, java.util.List<String> columns) {
        if (resolver.isEntity(source.getName())) {
            return;
        }
        BlockColumns blocks = new BlockColumns(resolver, rootVisibility::getBlock);
        Optional<ai.koryki.catalog.domain.Entity> entity =
                blocks.entity(source.getName()).flatMap(resolver.getModel()::getEntity);
        if (entity.isEmpty()) {
            return;
        }
        java.util.List<String> names = blocks.names(source.getName());
        for (String column : columns) {
            if (!names.contains(column)
                    && blocks.columnOf(entity.get().getName(), column).isEmpty()) {
                violations.add(
                        new Violation(
                                        Violation.UNKNOWN_COLUMN,
                                        anchor,
                                        Range.of(iqlToContext, anchor),
                                        Message.of(
                                                "column.not-in-block",
                                                column,
                                                source.getName(),
                                                String.join(", ", names)))
                                .suggesting(Suggest.closest(column, names)));
            }
        }
    }

    /** The source an alias names in the innermost scope that binds it. */
    private Source source(String alias) {
        IQLVisibilityContext scope = scopes.isEmpty() ? rootVisibility : scopes.peek();
        return scope == null ? null : scope.getSource(alias);
    }

    /**
     * A block bound to a placeholder has no set — same reason as in {@code
     * BlockLeadingSourceCollector}.
     */
    @Override
    public boolean visit(Deque<Object> deque, Block block) {
        if (block.getSet() == null) {
            return true;
        }
        blockIdToSelectMap.put(
                block.getId(), SelectScopeCollector.getLeadingSelect(block.getSet()));
        recursiveAliasToSourceMap = Walker.apply(block, new AliasToSourceCollector());

        return true;
    }

    @Override
    public void leave(Block block) {
        recursiveAliasToSourceMap = null;
    }

    @Override
    public boolean visit(Deque<Object> deque, Source source) {

        if (source.getCall() != null) {
            // a list made into rows is no table of the catalog: nothing to look up by name, and the
            // call is checked by the function validator
            return true;
        }
        if (recursiveAliasToSourceMap != null
                && recursiveAliasToSourceMap.containsKey(source.getName())) {
            // recursive source in CTE
            return true;
        }

        if (!blockIdToLeadingSourceMap.containsKey(source.getName())) {
            if (resolver.getModel().getEntity(source.getName()).isEmpty()) {
                violations.add(
                        new Violation(
                                        "schema",
                                        source,
                                        Range.of(iqlToContext, source),
                                        Message.of("source.invalid", source.getName()))
                                .suggesting(Suggest.closest(source.getName(), entityNames())));
            }
        }
        return true;
    }

    @Override
    public boolean visit(Deque<Object> deque, Field field) {

        Source selectTable = source(field.getAlias());
        if (selectTable == null) {
            reportOnce(unknownAlias(field, field.getAlias()));
        } else if (selectTable.getCall() != null) {
            checkRowsColumn(field, selectTable);
        } else {
            Select select = blockIdToSelectMap.get(selectTable.getName());
            if (select != null) {
                List<Out> outs = SqlQueryRenderer.collectOut(select);
                if (outs.stream().anyMatch(o -> match(field, o))) {
                    return true;
                } else {
                    violations.add(
                            new Violation(
                                            "schema",
                                            field,
                                            Range.of(iqlToContext, field),
                                            Message.of("column.header", field.getName()))
                                    .suggesting(headerSuggestions(field.getName(), outs)));
                }
            } else {
                Optional<ai.koryki.catalog.domain.Entity> optional =
                        resolver.getModel().getEntity(selectTable.getName());
                if (optional.isEmpty()) {
                    violations.add(
                            new Violation(
                                            "schema",
                                            field,
                                            Range.of(iqlToContext, field),
                                            Message.of("table.invalid", selectTable.getName()))
                                    .suggesting(
                                            Suggest.closest(selectTable.getName(), entityNames())));
                } else {
                    checkColumnExists(field, optional.get());
                }
            }
        }
        return true;
    }

    /**
     * The sibling of "unknown alias" and "invalid table", and it was missing: a field naming a
     * column the entity does not have passed validation untouched and blew up later in {@code
     * ExpressionTypeResolver.resolveField}, on a bare {@code Optional.get()}, as {@code
     * NoSuchElementException: No value present} — no position, no column name, nothing to act on.
     *
     * <p>A field resolves as one of the entity's declared attributes, and as nothing else. The
     * model is the language: what model.json does not list, KQL cannot name. This used to also
     * accept any physical column of the underlying table, which quietly made db.json a second
     * vocabulary — so a query could name a foreign key the model deliberately hides behind a link,
     * and only find out on the dialect whose schema happened to spell it differently. The corpus
     * already documented the strict rule as though it were in force; only this method disagreed.
     *
     * <p>The attribute must be named as the <em>model</em> names it. {@code Entity#getAttribute}
     * also answers to an attribute's physical {@code column} override, which is the same second
     * vocabulary arriving by a side door — under the German model it would accept {@code
     * o.order_id} for {@code bestell_id}. {@link #attribute} does not.
     *
     * <p>The schema is not consulted at all any more, and with it goes the early return taken when
     * the table was absent from db.json — that return silently switched off column checking for the
     * whole entity. Nothing is lost: {@link Violation#UNKNOWN_COLUMN} stays the category, so a
     * shared corpus can still skip a fixture on the dialects whose model lacks the column.
     *
     * <p>The alias is resolved in its own scope (see {@link #scopes}), so this reports on every
     * field rather than only on aliases bound once in the whole query — the compromise the flat map
     * forced.
     */
    private void checkColumnExists(Field field, ai.koryki.catalog.domain.Entity entity) {
        if (attribute(entity, field.getName()).isPresent()) {
            return;
        }
        violations.add(
                new Violation(
                                Violation.UNKNOWN_COLUMN,
                                field,
                                Range.of(iqlToContext, field),
                                Message.of("column.unknown", field.getName(), entity.getName()))
                        .suggesting(columnSuggestions(entity, field.getName())));
    }

    /**
     * A field of a list made into rows is a column of its rows: a field of the element, {@code
     * value} for an element that is no struct, or {@code ordinal}. A list whose type is not known
     * has no rows to check against; the function validator has said why.
     */
    private void checkRowsColumn(Field field, Source source) {
        ai.koryki.iql.typing.RowType rows = rootVisibility.rowsOf(source);
        if (rows == null
                || ai.koryki.iql.typing.UnnestRows.type(rows.element(), field.getName()) != null) {
            return;
        }
        List<String> columns = ai.koryki.iql.typing.UnnestRows.columns(rows.element());
        List<String> words =
                rows.level() == null
                        ? columns
                        : columns.stream().map(rows.level()::written).toList();
        violations.add(
                new Violation(
                                Violation.UNKNOWN_COLUMN,
                                field,
                                Range.of(iqlToContext, field),
                                Message.of(
                                        "column.rows",
                                        field.getName(),
                                        field.getAlias(),
                                        String.join(", ", words)))
                        .suggesting(Suggest.closest(field.getName(), words)));
    }

    /**
     * A block returns a column under its header, and under its own name only when it has none.
     *
     * <p>The name behind a header used to be accepted as well. {@code WITH b AS (FIND orders o
     * FETCH o.customer_id cust) FIND b x FETCH x.customer_id} was valid then, and failed in the
     * database.
     */
    private static boolean match(Field column, Out o) {
        return column.getName().equals(BlockColumns.name(o));
    }

    /** The header a block gave the column that was meant, else the headers spelled alike. */
    private static List<String> headerSuggestions(String column, List<Out> outs) {
        List<String> renamed =
                outs.stream()
                        .filter(o -> o.getHeader() != null)
                        .filter(o -> o.getExpression().getField() != null)
                        .filter(o -> column.equals(o.getExpression().getField().getName()))
                        .map(Out::getHeader)
                        .distinct()
                        .toList();
        return renamed.isEmpty() ? Suggest.closest(column, headerNames(outs)) : renamed;
    }

    /**
     * The attribute this entity exposes under exactly this name.
     *
     * <p>Deliberately narrower than {@code Entity#getAttribute}, which also matches an attribute's
     * physical {@code column} override. That override is how the model maps its own name onto the
     * database's; it is not a second name the query may use. Rendering is unaffected — the
     * renderers go through {@code LinkResolver.getDialectColumn}, which is already name-only.
     */
    private static Optional<ai.koryki.catalog.domain.Attribute> attribute(
            ai.koryki.catalog.domain.Entity entity, String name) {
        return entity.getAttributes().stream().filter(a -> a.getName().equals(name)).findFirst();
    }

    /**
     * The names this entity exposes — the only candidates worth offering for one of its columns.
     */
    private static List<String> attributeNames(ai.koryki.catalog.domain.Entity entity) {
        return entity.getAttributes().stream()
                .map(ai.koryki.catalog.domain.Attribute::getName)
                .toList();
    }

    /**
     * What to write instead of a column name this entity does not expose.
     *
     * <p>Two different questions, and only the second is guesswork. If the name is the
     * <em>physical</em> spelling of an attribute — its {@code column} override — then nothing needs
     * to be inferred: the model itself says which attribute owns that column, and that one name is
     * the answer. String distance cannot reach it, because a model may translate as well as rename,
     * and {@code order_id} resembles {@code bestell_id} not at all.
     *
     * <p>Only when the name maps to no column at all is it treated as a typo and measured against
     * the entity's attributes.
     */
    private static List<String> columnSuggestions(
            ai.koryki.catalog.domain.Entity entity, String name) {
        Optional<ai.koryki.catalog.domain.Attribute> physical = entity.getAttribute(name);
        if (physical.isPresent()) {
            return List.of(physical.get().getName());
        }
        return Suggest.closest(name, attributeNames(entity));
    }

    private List<String> entityNames() {
        return resolver.getModel().getEntities().stream()
                .map(ai.koryki.catalog.domain.Entity::getName)
                .toList();
    }

    /**
     * The aliases bound where this field is written — see {@link IQLVisibilityContext#aliases()}.
     */
    private java.util.Set<String> aliases() {
        IQLVisibilityContext scope = scopes.isEmpty() ? rootVisibility : scopes.peek();
        return scope == null ? java.util.Set.of() : scope.aliases();
    }

    /** The names a field may use to reach into a block: whatever {@link #match} accepts. */
    private static List<String> headerNames(List<Out> outs) {
        List<String> names = new ArrayList<>();
        for (Out o : outs) {
            String name = BlockColumns.name(o);
            if (name != null) {
                names.add(name);
            }
        }
        return names;
    }
}
