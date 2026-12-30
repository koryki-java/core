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
package ai.koryki.iql;

import ai.koryki.antlr.KorykiaiException;
import ai.koryki.antlr.Message;
import ai.koryki.antlr.Range;
import ai.koryki.antlr.RangeException;
import ai.koryki.antlr.Text;
import ai.koryki.catalog.RelationCondition;
import ai.koryki.catalog.schema.Relation;
import ai.koryki.catalog.types.CoreTypeFamily;
import ai.koryki.catalog.types.TypeDescriptor;
import ai.koryki.catalog.types.WallClockEncoding;
import ai.koryki.iql.functions.FunctionRenderer;
import ai.koryki.iql.logic.NodeType;
import ai.koryki.iql.logic.Normalizer;
import ai.koryki.iql.query.*;
import ai.koryki.iql.typing.ExpressionTypeResolver;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import org.antlr.v4.runtime.RuleContext;

public class SqlSelectRenderer {

    public static final String HAVING = "HAVING";
    public static final String WHERE = "WHERE";
    public static final String GROUP_BY = "GROUP BY";
    public static final String ORDER_BY = "ORDER BY";
    public static final String WITH = "WITH";
    public static final String ASC = "ASC";
    public static final String DESC = "DESC";
    public static final String SELECT = "SELECT";

    private final Identifier identifier;

    protected LinkResolver resolver;
    private final SqlDialect dialect;
    private final FunctionRenderer functionRenderer;
    protected IQLVisibilityContext visibilityContext;
    private final Map<Object, RuleContext> iqlToContext;
    private final ZoneId modelZone;

    private final String signature;

    public SqlSelectRenderer(
            Identifier identifier,
            Map<Object, RuleContext> iqlToContext,
            LinkResolver resolver,
            IQLVisibilityContext visibilityContext,
            SqlDialect dialect,
            ZoneId modelZone) {
        this(identifier, iqlToContext, resolver, visibilityContext, dialect, modelZone, null);
    }

    public SqlSelectRenderer(
            Identifier identifier,
            Map<Object, RuleContext> iqlToContext,
            LinkResolver resolver,
            IQLVisibilityContext visibilityContext,
            SqlDialect dialect,
            ZoneId modelZone,
            String signature) {
        this.identifier = identifier;
        this.iqlToContext = iqlToContext;
        this.resolver = resolver;
        this.visibilityContext = visibilityContext;
        this.dialect = dialect;
        this.functionRenderer = dialect.getFunctionRenderer();
        this.modelZone = modelZone;
        this.signature = signature;
    }

    public ZoneId getModelZone() {
        return modelZone;
    }

    /** Cached once per renderer — the dialect's registry is built on construction, not per node. */
    public FunctionRenderer getFunctionRenderer() {
        return functionRenderer;
    }

    private java.util.Set<String> ordinalAliases = java.util.Set.of();

    protected String toSql(Select select, int indent) {
        ordinalAliases = ai.koryki.iql.typing.UnnestColumnUse.ordinalAliases(select);
        filledSources = filledSources(select);
        String outside = distinctSortedOutside(select, indent);
        if (outside != null) {
            return outside;
        }
        StringBuilder b = new StringBuilder();

        b.append(selectClause(select, indent));
        b.append(fromClause(select, indent));
        b.append(filterClause(select, indent));

        b.append(groupbyClause(select, indent));
        b.append(havingClause(select, indent));

        String orderBy = orderbyClause(select, indent);
        b.append(orderBy);

        if (select.getLimit() > 0) {
            b.append(dialect.limitClause(select.getLimit(), !orderBy.isBlank(), indent));
        }
        return b.toString();
    }

    /**
     * {@code SELECT DISTINCT} with a sort that needs a key besides the columns of the result, for a
     * database that refuses such a key there: the distinct rows become a derived table and the sort
     * goes around it. Null when the plain form will do.
     */
    private String distinctSortedOutside(Select select, int indent) {
        List<Order> orders = orders(select);
        if (!select.isDistinct()
                || !dialect.sortsDistinctOutside()
                || orders.stream()
                        .noneMatch(
                                o -> saysNulls(o.getExpression(), o.getSort(), o.isNullsFirst()))) {
            return null;
        }
        List<Out> out = SqlQueryRenderer.collectOut(select);
        List<String> columns = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Map<String, String> byExpression = new HashMap<>();
        for (int i = 0; i < out.size(); i++) {
            Out o = out.get(i);
            String column = "c" + (i + 1);
            String sql = toSql(o.getExpression(), indent + 1);
            names.add(column);
            byExpression.putIfAbsent(sql, column);
            String header = null;
            if (o.getHeader() != null) {
                header = normal(o.getHeader());
            } else if (o.getExpression().getField() != null) {
                header = sql.substring(sql.lastIndexOf('.') + 1);
            }
            columns.add(header == null ? column : column + " AS " + header);
        }
        List<String> keys = new ArrayList<>();
        for (Order o : orders) {
            String column = byExpression.get(toSql(o.getExpression(), indent + 1));
            if (column == null) {
                // not in the result: the database refuses the query, whatever its form
                return null;
            }
            keys.add(orderItem(column, o.getExpression(), o.getSort(), o.isNullsFirst()));
        }
        StringBuilder b = new StringBuilder();
        b.append(indent(indent)).append(SELECT).append(SqlRenderer.NL);
        b.append(indent(indent + 2));
        b.append(String.join(SqlRenderer.NL + indent(indent) + ", ", columns));
        b.append(SqlRenderer.NL);
        b.append(indent(indent)).append("FROM (").append(SqlRenderer.NL);
        b.append(selectClause(select, indent + 1));
        b.append(fromClause(select, indent + 1));
        b.append(filterClause(select, indent + 1));
        b.append(groupbyClause(select, indent + 1));
        b.append(havingClause(select, indent + 1));
        b.append(indent(indent)).append(") AS distinct_rows (");
        b.append(String.join(", ", names)).append(")").append(SqlRenderer.NL);
        b.append(orderbyClause(keys, indent));
        if (select.getLimit() > 0) {
            b.append(dialect.limitClause(select.getLimit(), true, indent));
        }
        return b.toString();
    }

    private String selectClause(Select select, int indent) {
        StringBuilder b = new StringBuilder();
        b.append(indent(indent)).append(SELECT);
        b.append(SqlRenderer.NL);

        if (signature != null && !signature.isBlank()) {

            b.append(indent(indent + 2))
                    .append(Text.lineComment("-- ", signature))
                    .append(SqlRenderer.NL);
        }

        b.append(indent(indent + 2));

        if (select.isDistinct()) {
            b.append(indent(indent)).append("DISTINCT ");
        }

        List<Out> out = SqlQueryRenderer.collectOut(select);

        if (out.isEmpty()) {
            b.append("1").append(SqlRenderer.NL);
        } else {
            b.append(selectClause(out, indent));
        }
        return b.toString();
    }

    private String fromClause(Select select, int indent) {
        return fromClause(select.getStart(), select.getJoin(), indent);
    }

    private String fromClause(Source start, List<Join> join, int indent) {
        StringBuilder b = new StringBuilder();
        b.append(indent(indent)).append("FROM");
        b.append(SqlRenderer.NL);
        b.append(indent(indent + 1)).append(toSql(start, indent + 1));
        b.append(SqlRenderer.NL);
        b.append(toSql(start, join, indent + 1));
        return b.toString();
    }

    private String selectClause(List<Out> out, int indent) {
        StringBuilder b = new StringBuilder();
        String s =
                out.stream()
                        .map(o -> toSql(o, indent + 1))
                        .collect(Collectors.joining(SqlRenderer.NL + indent(indent) + ", "));
        b.append(s);
        b.append(SqlRenderer.NL);
        return b.toString();
    }

    protected String toSql(Source source, int indent) {
        if (source.getCall() != null) {
            throw new KorykiaiException(
                    "a list made into rows, "
                            + source.getCall().getFunc()
                            + ", is not rendered yet");
        }
        StringBuilder b = new StringBuilder();

        b.append(qualified(source, normal(toSql(source))));
        if (source.getAlias() != null) {
            b.append(" ").append(normal(source.getAlias()));
        }
        return b.toString();
    }

    protected String toSql(Source source) {
        return resolver.getPhysicalTable(source.getName()).orElse(source.getName());
    }

    /**
     * The table behind the names in front of it, each part rendered as the one name it is. Blocks
     * are never qualified. A qualifier deeper than the dialect can write is refused: the engine
     * would read {@code a.b.c} as something other than what the catalog says.
     */
    private String qualified(Source source, String rendered) {
        if (resolver.getTableIdentifier(source.getName()).isEmpty()) {
            return rendered;
        }
        List<String> parts = resolver.getQualifier(source.getName());
        if (parts.size() > dialect.maxQualifierParts()) {
            throw new KorykiaiException(
                    "table "
                            + source.getName()
                            + ": a qualifier of "
                            + parts.size()
                            + " parts, and the dialect writes at most "
                            + dialect.maxQualifierParts());
        }
        StringBuilder b = new StringBuilder();
        for (String part : parts) {
            b.append(normal(part)).append(".");
        }
        return b.append(rendered).toString();
    }

    protected String toSql(Out out, int indent) {
        String sql = renderOut(out.getExpression(), out, indent);
        if (out.getHeader() != null) {
            sql = sql + " AS " + normal(out.getHeader());
        }
        return sql;
    }

    protected String renderOut(Expression expression, Out out, int indent) {
        return toSql(expression, indent);
    }

    private String filterClause(Select select, int indent) {
        String w = filterClause(select.getStart(), select.getJoin(), select.getFilter(), indent);

        if (!w.isEmpty()) {
            String r = indent(indent) + WHERE + SqlRenderer.NL;
            return r + w;
        } else {
            return "";
        }
    }

    private String filterClause(
            Source start, List<Join> join, LogicalExpression filter, int indent) {
        StringBuilder b = new StringBuilder();

        b.append(toSql(start, combinedFilter(start, join, filter), indent, true));

        if (!b.isEmpty()) {
            b.append(SqlRenderer.NL);
        }

        return b.toString();
    }

    private LogicalExpression combinedFilter(
            Source start, List<Join> join, LogicalExpression filter) {
        List<LogicalExpression> filters = new ArrayList<>();
        if (start.getFilter() != null) {
            filters.add(start.getFilter());
        }
        filters.addAll(collectInnerFilter(join));
        if (filter != null) {
            filters.add(filter);
        }

        return Normalizer.normalize(LogicalExpression.and(filters));
    }

    protected List<LogicalExpression> collectInnerFilter(List<Join> join) {
        // inner joins only: an optional join's filter renders in its LEFT JOIN ... ON, not the
        // WHERE
        return collectClause(join, Source::getFilter, true);
    }

    protected List<LogicalExpression> collectHaving(List<Join> join) {
        // HAVING is collected from every join, optional ones included
        return collectClause(join, Source::getHaving, false);
    }

    private static List<LogicalExpression> collectClause(
            List<Join> join,
            java.util.function.Function<Source, LogicalExpression> slot,
            boolean innerOnly) {
        List<LogicalExpression> l = new ArrayList<>();
        for (Join j : join) {
            if (innerOnly && j.isOptional()) {
                continue;
            }
            Source s = j.getSource();
            if (s != null) {
                LogicalExpression e = slot.apply(s);
                if (e != null) {
                    l.add(e);
                }
            }
            l.addAll(collectClause(j.getJoin(), slot, innerOnly));
        }
        return l;
    }

    protected List<Group> collectGroup(List<Join> join) {
        List<Group> l = new ArrayList<>();
        for (Join j : join) {
            if (j.getSource() != null) {
                l.addAll(j.getSource().getGroup());
            }
            l.addAll(collectGroup(j.getJoin()));
        }
        return l;
    }

    protected List<Order> collectOrder(List<Join> join) {
        List<Order> l = new ArrayList<>();
        for (Join j : join) {
            if (j.getSource() != null) {
                l.addAll(j.getSource().getOrder());
            }
            l.addAll(collectOrder(j.getJoin()));
        }
        return l;
    }

    private static <T> void sortByFetchPosition(
            List<T> list, java.util.function.ToIntFunction<T> idx) {
        SqlQueryRenderer.sortByFetchPosition(list, idx);
    }

    private String groupbyClause(Select select, int indent) {

        List<Group> list = new ArrayList<>();
        if (select.getGroup() != null) {
            list.addAll(select.getGroup());
        }
        list.addAll(select.getStart().getGroup());
        list.addAll(collectGroup(select.getJoin()));
        sortByFetchPosition(list, Group::getIdx);

        return groupbyClause(select.isRollup(), list, indent);
    }

    private String groupbyClause(boolean rollup, Source start, List<Join> join, int indent) {

        List<Group> list = new ArrayList<>();
        if (start.getGroup() != null) {
            list.addAll(start.getGroup());
        }
        list.addAll(collectGroup(join));
        sortByFetchPosition(list, Group::getIdx);

        return groupbyClause(rollup, list, indent);
    }

    private String groupbyClause(boolean rollup, List<Group> list, int indent) {

        String group =
                list.stream()
                        .map(o -> toSql(o, indent + 1))
                        .collect(Collectors.joining(SqlRenderer.NL + indent(indent) + ", "));

        if (group.length() > 0) {
            StringBuilder b = new StringBuilder();
            b.append(indent(indent) + GROUP_BY);
            if (rollup) {
                b.append(dialect.rollupPrefix());
            }
            b.append(SqlRenderer.NL);
            b.append(indent(indent + 2) + group);
            if (rollup) {
                b.append(dialect.rollupSuffix());
            }
            b.append(SqlRenderer.NL);
            return b.toString();
        }
        return "";
    }

    protected String toSql(Group group, int indent) {
        StringBuilder b = new StringBuilder();

        b.append(toSql(group.getExpression(), indent));
        return b.toString();
    }

    private String havingClause(Select select, int indent) {
        return havingClause(select.getStart(), select.getJoin(), select.getHaving(), indent);
    }

    private String havingClause(
            Source start, List<Join> join, LogicalExpression having, int indent) {
        StringBuilder b = new StringBuilder();

        List<LogicalExpression> havings = new ArrayList<>();
        if (start.getHaving() != null) {
            havings.add(start.getHaving());
        }
        havings.addAll(collectHaving(join));
        if (having != null) {
            havings.add(having);
        }

        LogicalExpression all = LogicalExpression.and(havings);
        all = Normalizer.normalize(all);
        b.append(toSql(start, all, indent, true));

        if (b.length() > 0) {
            b.append(SqlRenderer.NL);
        }

        String w = b.toString();
        if (!w.isEmpty()) {
            String r = indent(indent) + HAVING + SqlRenderer.NL;
            return r + w;
        } else {
            return "";
        }
    }

    private String orderbyClause(Select select, int indent) {
        return orderbyClause(
                orders(select).stream().map(o -> toSql(o, indent + 1)).toList(), indent);
    }

    private List<Order> orders(Select select) {
        List<Order> list = new ArrayList<>();
        if (select.getStart().getOrder() != null) {
            list.addAll(select.getStart().getOrder());
        }
        list.addAll(collectOrder(select.getJoin()));
        list.addAll(select.getOrder());
        sortByFetchPosition(list, Order::getIdx);

        return list;
    }

    private String orderbyClause(List<String> list, int indent) {

        String order = String.join(SqlRenderer.NL + indent(indent) + ", ", list);

        if (order.length() > 0) {
            StringBuilder b = new StringBuilder();
            b.append(indent(indent) + ORDER_BY);
            b.append(SqlRenderer.NL);
            b.append(indent(indent + 2) + order);
            b.append(SqlRenderer.NL);
            return b.toString();
        } else {
            return "";
        }
    }

    protected String toSql(Order order, int indent) {
        return orderItem(
                toSql(order.getExpression(), indent),
                order.getExpression(),
                order.getSort(),
                order.isNullsFirst());
    }

    /** One sort key. Where NULL goes is written only if the database would put it elsewhere. */
    private String orderItem(
            String sql, Expression expression, Order.SORT sort, boolean nullsFirst) {
        String direction = sort == null ? "" : " " + (sort == Order.SORT.ASC ? ASC : DESC);
        return saysNulls(expression, sort, nullsFirst)
                ? dialect.orderNulls(sql, direction, nullsFirst)
                : sql + direction;
    }

    private boolean saysNulls(Expression expression, Order.SORT sort, boolean nullsFirst) {
        Boolean byItself = dialect.sortsNullsFirst(sort == Order.SORT.DESC);
        return (byItself == null || byItself != nullsFirst) && mayBeNull(expression);
    }

    /** Functions that answer every row, whatever their arguments. */
    private static final java.util.Set<String> NEVER_NULL =
            java.util.Set.of(
                    "count",
                    "count_distinct",
                    "row_number",
                    "rank",
                    "dense_rank",
                    "percent_rank",
                    "cume_dist",
                    "ntile");

    /**
     * Whether a sort key can be NULL. No only for what is sure: a count or a rank, and a column the
     * catalog declares not null of a table that no outer join and no ROLLUP leaves empty.
     */
    private boolean mayBeNull(Expression expression) {
        if (expression.getFunction() != null) {
            return !NEVER_NULL.contains(
                    expression.getFunction().getFunc().toLowerCase(Locale.ROOT));
        }
        Field field = expression.getField();
        if (field == null || field.getAlias() == null) {
            return true;
        }
        Source source = filledSources.get(field.getAlias());
        return source == null
                || resolver.getTableIdentifier(source.getName())
                        .flatMap(id -> ai.koryki.catalog.Tables.find(resolver.getSchema(), id))
                        .flatMap(t -> ai.koryki.catalog.Tables.column(t, field.getName()))
                        .filter(c -> Boolean.FALSE.equals(c.getNullable()))
                        .isEmpty();
    }

    /** By alias, the sources of the select being rendered that have a row in every row of it. */
    private Map<String, Source> filledSources = Map.of();

    private static Map<String, Source> filledSources(Select select) {
        Map<String, Source> filled = new HashMap<>();
        if (!select.isRollup()) {
            filled.put(select.getStart().getAlias(), select.getStart());
            if (!addFilled(select.getJoin(), filled)) {
                return Map.of();
            }
        }
        return filled;
    }

    /** False when a full join is among them, which can leave any source empty. */
    private static boolean addFilled(List<Join> joins, Map<String, Source> filled) {
        for (Join join : joins) {
            if (join.getKind() == JoinKind.FULL) {
                return false;
            }
            if (join.isOptional()) {
                if (hasFullJoin(join.getJoin())) {
                    return false;
                }
                continue;
            }
            if (join.getSource() != null) {
                filled.put(join.getSource().getAlias(), join.getSource());
            }
            if (!addFilled(join.getJoin(), filled)) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasFullJoin(List<Join> joins) {
        return joins.stream()
                .anyMatch(j -> j.getKind() == JoinKind.FULL || hasFullJoin(j.getJoin()));
    }

    protected String toSql(Source left, List<Join> join, int indent) {
        return toSql(left, join, indent, false);
    }

    private String toSql(Source left, List<Join> join, int indent, boolean underOptional) {
        StringBuilder b = new StringBuilder();

        for (Join j : join) {
            b.append(toSql(left, j, indent + 1, underOptional));
            b.append(
                    toSql(j.getSource(), j.getJoin(), indent + 2, underOptional || j.isOptional()));
        }
        return b.toString();
    }

    private String toSql(Source left, Join join, int indent, boolean underOptional) {
        StringBuilder b = new StringBuilder();

        b.append(indent(indent));
        if (join.getSource() != null) {
            if (join.getSource().getCall() != null) {
                return b.append(unnestJoin(join, underOptional, indent)).toString();
            }
            JoinKind kind = join.getKind();
            // A CROSS join has no condition. A relation without columns and without a condition
            // is the same thing written in the catalog.
            String on = kind == JoinKind.CROSS ? "" : joinColumns(left, join, indent + 1);
            if (on.isBlank() && kind == JoinKind.INNER) {
                kind = JoinKind.CROSS;
            }
            switch (kind) {
                case LEFT -> b.append("LEFT OUTER ");
                case FULL -> {
                    if (!dialect.supportsFullJoin()) {
                        throw new RangeException(
                                Range.of(iqlToContext, join),
                                Message.of("join.full-source", join.getSource().getName()));
                    }
                    b.append("FULL OUTER ");
                }
                case CROSS -> b.append("CROSS ");
                default -> b.append("INNER ");
            }
            b.append("JOIN ");
            b.append(toSql(join.getSource(), indent));
            if (kind == JoinKind.CROSS) {
                if ((underOptional || join.isOptional()) && join.getSource().getFilter() != null) {
                    throw new RangeException(
                            Range.of(iqlToContext, join),
                            Message.of("join.cross-filter", join.getSource().getName()));
                }
                b.append(SqlRenderer.NL);
                return b.toString();
            }
            if (on.isBlank()) {
                throw new RangeException(
                        Range.of(iqlToContext, join),
                        Message.of("join.outer", join.getSource().getName()));
            }
            b.append(" ON");
            b.append(SqlRenderer.NL);

            b.append(on);
            b.append(SqlRenderer.NL);

            // an optional join's filter belongs in its ON clause (WHERE would defeat LEFT
            // semantics); the same holds for every join nested below an optional one, whose
            // subtree collectInnerFilter deliberately keeps out of the WHERE clause
            if ((join.isOptional() || underOptional) && join.getSource().getFilter() != null) {

                String e = toSql(join.getSource(), join.getSource().getFilter(), indent, true);

                if (!e.isEmpty()) {
                    b.append(indent(indent) + "AND" + SqlRenderer.NL + e);
                    b.append(SqlRenderer.NL);
                }
            }
        } else {
            b.append("AND");
            b.append(SqlRenderer.NL);
            b.append(joinColumns(left, join, indent - 1));
            b.append(SqlRenderer.NL);
        }
        return b.toString();
    }

    private String toSql(Source parent, LogicalExpression expression, int indent, boolean leading) {

        String prefix = "";
        if (leading) {
            prefix = indent(indent + 1);
        }

        if (expression.isNot()) {
            String folded = foldedNegation(parent, expression.getChildren().get(0), indent);
            if (folded != null) {
                return prefix + folded;
            }
            unknownMatters++;
            try {
                return prefix
                        + "NOT ("
                        + toSql(parent, expression.getChildren().get(0), indent + 1, false)
                        + ")";
            } finally {
                unknownMatters--;
            }
        } else if (expression.isValue()) {
            if (unknownMatters == 0) {
                String containment =
                        JsonContainment.render(
                                this, expression.getUnaryRelationalExpression(), indent + 1);
                if (containment != null) {
                    return prefix + containment;
                }
            }
            return prefix + toSql(parent, expression.getUnaryRelationalExpression(), indent + 1);
        } else {
            StringBuilder b = new StringBuilder();

            String delim =
                    SqlRenderer.NL
                            + indent(indent + 1)
                            + expression.getType().name()
                            + SqlRenderer.NL;
            // Comparisons of one map's keys that an index answers as containment are merged into
            // one; only where an unknown is as good as false (see JsonContainment)
            Map<Integer, String> merged =
                    unknownMatters == 0 && expression.getType() == NodeType.AND
                            ? JsonContainment.merge(this, expression.getChildren(), indent + 1)
                            : Map.of();
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < expression.getChildren().size(); i++) {
                String replacement = merged.get(i);
                if (replacement == null) {
                    parts.add(
                            toSqlChild(
                                    parent, expression, expression.getChildren().get(i), indent));
                } else if (!replacement.isEmpty()) {
                    parts.add(indent(indent + 2) + replacement);
                }
            }
            b.append(String.join(delim, parts));
            return b.toString();
        }
    }

    /**
     * How many negations, or places where an unknown is a value and not a missing row, the
     * expression being rendered is inside. A comparison is only asked as containment at zero.
     */
    private int unknownMatters;

    /**
     * A negation folded into the negated thing itself — {@code x IS NOT NULL}, {@code x NOT IN
     * (…)}, {@code NOT EXISTS (…)} — rather than wrapped as {@code NOT (…)}. Null when there is no
     * such form and the structural negation stands.
     */
    private String foldedNegation(Source parent, LogicalExpression child, int indent) {
        if (!child.isValue()) {
            return null;
        }
        UnaryLogicalExpression u = child.getUnaryRelationalExpression();
        if (u == null || u.getNode() != null || u.getPlaceholder() != null) {
            return null;
        }
        if (u.getExists() != null) {
            return "NOT " + toSql(parent, u.getExists(), indent + 1).stripLeading();
        }
        if (u.getLeft() == null || u.getOp() == null) {
            return null;
        }
        return dialect.renderComparison(
                this,
                u.getLeft(),
                resolveType(u.getLeft()),
                u.getOp(),
                u.getRight(),
                indent + 2,
                true);
    }

    private String toSqlChild(
            Source parent, LogicalExpression node, LogicalExpression child, int indent) {
        String s = toSql(parent, child, indent + 1, true);
        // OR binds looser than AND in SQL: a bare OR child between AND siblings must keep its
        // grouping.
        // effectiveType, not getType: a single-child AND/OR wrapper renders as its content, so an
        // OR
        // hiding under one still needs the parens.
        if (node.getType() == NodeType.AND
                && child.effectiveType() == NodeType.OR
                && node.getChildren().size() > 1) {
            return indent(indent + 1)
                    + "("
                    + SqlRenderer.NL
                    + s
                    + SqlRenderer.NL
                    + indent(indent + 1)
                    + ")";
        }
        return s;
    }

    private String toSql(Source parent, UnaryLogicalExpression unaryLogicalExpression, int indent) {
        if (unaryLogicalExpression.getExists() != null) {
            return SqlRenderer.NL + toSql(parent, unaryLogicalExpression.getExists(), indent);
        } else if (unaryLogicalExpression.getNode() != null) {
            return "("
                    + SqlRenderer.NL
                    + toSql(parent, unaryLogicalExpression.getNode(), indent, false)
                    + SqlRenderer.NL
                    + indent(indent)
                    + ")";
        } else {
            Expression left = unaryLogicalExpression.getLeft();
            List<Expression> right = unaryLogicalExpression.getRight();
            String op = unaryLogicalExpression.getOp();
            boolean bare =
                    right.isEmpty()
                            && (op == null || op.isBlank())
                            && unaryLogicalExpression.getPlaceholder() == null;
            if (bare && left.getFunction() != null) {
                // A boolean function used as a predicate. Dialects that cannot use the value form
                // in a WHERE (SQL Server's BIT) supply the comparison here instead.
                String predicateSql = toSqlPredicate(left, indent);
                if (predicateSql != null) {
                    return predicateSql;
                }
            }
            if (bare && left.getBool() != null) {
                return dialect.booleanLiteralPredicate(left.getBool());
            }
            TypeDescriptor leftType = resolveType(left);
            if (bare) {
                return dialect.booleanPredicate(toSql(left, indent), leftType);
            }
            if ("IN".equalsIgnoreCase(op) && right.size() == 1 && isList(right.get(0))) {
                // x IN list is the question list_contains(list, x) asks
                Function contains = new Function();
                contains.setFunc("list_contains");
                contains.getArguments().add(right.get(0));
                contains.getArguments().add(left);
                Expression call = new Expression();
                call.setFunction(contains);
                String predicateSql = toSqlPredicate(call, indent);
                return predicateSql != null
                        ? predicateSql
                        : dialect.booleanPredicate(toSql(call, indent), TypeDescriptor.BOOLEAN);
            }
            return dialect.renderComparison(this, left, leftType, op, right, indent);
        }
    }

    private boolean isList(Expression expression) {
        try {
            TypeDescriptor type = resolveType(expression);
            return type != null && CoreTypeFamily.ARRAY.equals(type.getTypeFamily());
        } catch (RuntimeException unresolved) {
            return false;
        }
    }

    public static boolean isSet(String op) {
        return "IN".equalsIgnoreCase(op);
    }

    public static boolean isInterval(String op) {
        return "BETWEEN".equalsIgnoreCase(op);
    }

    private String toSql(Source left, Exists exists, int indent) {

        StringBuilder b = new StringBuilder();

        b.append(indent(indent) + "EXISTS (");
        b.append(SqlRenderer.NL);

        SqlSelectRenderer s2s = subSelect(iqlToContext, exists);
        b.append(s2s.existsSubselect(startOf(exists, left), exists, indent));

        b.append(indent(indent) + ")");

        return b.toString();
    }

    /** The source an EXISTS starts from: the one it names, which need not be the leading one. */
    private Source startOf(Exists exists, Source leading) {
        if (exists.getParent() == null) {
            return leading;
        }
        Source start = visibilityContext.getSource(exists.getParent());
        if (start == null) {
            throw new KorykiaiException(
                    "unknown source alias '" + exists.getParent() + "' in EXISTS");
        }
        return start;
    }

    protected SqlSelectRenderer subSelect(Map<Object, RuleContext> iqlToContext, Object child) {
        return new SqlSelectRenderer(
                identifier,
                iqlToContext,
                resolver,
                visibilityContext.child(child),
                dialect,
                modelZone);
    }

    private String existsSubselect(Source left, Exists exists, int indent) {
        StringBuilder b = new StringBuilder();
        b.append(indent(indent + 1)).append(SELECT);
        b.append(SqlRenderer.NL);
        b.append(indent(indent + 2)).append("1");
        b.append(SqlRenderer.NL);

        b.append(fromClause(exists.getStart(), exists.getJoin(), indent));

        // exists.getFilter() holds what PushLogicalExpressionRule could not push into a source:
        // top-level OR/NOT and conjuncts referencing outer aliases (correlated residuals).
        String w = filterClause(exists.getStart(), exists.getJoin(), exists.getFilter(), indent);

        String j = joinCols(left, exists, indent + 1);

        b.append(indent(indent)).append(WHERE);
        b.append(SqlRenderer.NL);
        b.append(j);
        b.append(SqlRenderer.NL);
        if (!w.isEmpty()) {
            b.append(indent(indent)).append("AND");
            b.append(SqlRenderer.NL);
            LogicalExpression combined =
                    combinedFilter(exists.getStart(), exists.getJoin(), exists.getFilter());
            if (combined.effectiveType() == NodeType.OR) {
                // textually ANDed with the join correlation above: an OR-headed
                // filter must keep its grouping against SQL operator precedence
                b.append(indent(indent + 1)).append("(").append(SqlRenderer.NL);
                b.append(w);
                b.append(indent(indent + 1)).append(")").append(SqlRenderer.NL);
            } else {
                b.append(w);
            }
        }

        b.append(groupbyClause(false, exists.getStart(), exists.getJoin(), indent));
        b.append(havingClause(exists.getStart(), exists.getJoin(), exists.getHaving(), indent));
        return b.toString();
    }

    private String joinCols(Source left, Exists exists, int indent) {
        String msg = left.getName() + (left.getAlias() != null ? " " + left.getAlias() : "");
        String crit = exists.getCrit();
        Source right = exists.getStart();

        boolean invers = exists.getColumns() == null && resolver.isInverse(exists.getCrit());

        Source first = invers ? right : left;
        Source second = invers ? left : right;
        // Explicit columns are the correlation. Dropping them here made the renderer look the
        // relation up instead, and for two tables with a relationship of their own (employees and
        // employees, reports_to) it answered a different question than the one that was written.
        return joinColumns(
                Range.of(iqlToContext, first),
                indent,
                first.getName(),
                first.getAlias(),
                second.getName(),
                second.getAlias(),
                crit,
                msg,
                right,
                exists.getColumns());
    }

    private String joinColumns(Source left, Join join, int indent) {

        String msg = left.getName() + (left.getAlias() != null ? " " + left.getAlias() : "");
        String crit = join.getCrit();
        String leftName = left.getName();
        String leftAlias = left.getAlias();

        Source rightSource = null;
        if (join.getRef() != null) {
            rightSource = visibilityContext.getSource(join.getRef());
        } else {
            rightSource = join.getSource();
        }

        String rightName = rightSource.getName();
        String rightAlias = join.getRef() != null ? join.getRef() : join.getSource().getAlias();

        // With explicit columns there is no criterion to invert, and no need: the author wrote
        // which side is which, so start stays start.
        JoinColumns explicit = join.getColumns();
        boolean inverse = explicit == null && resolver.isInverse(join.getCrit());

        String startName = inverse ? rightName : leftName;
        String startAlias = inverse ? rightAlias : leftAlias;
        String endName = inverse ? leftName : rightName;
        String endAlias = inverse ? leftAlias : rightAlias;

        return joinColumns(
                Range.of(iqlToContext, join),
                indent,
                startName,
                startAlias,
                endName,
                endAlias,
                crit,
                msg,
                rightSource,
                explicit);
    }

    private String joinColumns(
            Range range,
            int indent,
            String startName,
            String startAlias,
            String endName,
            String endAlias,
            String crit,
            String msg,
            Source right,
            JoinColumns explicit) {

        String firstQualifier = startAlias != null ? startAlias : startName;
        String secondQualifier = endAlias != null ? endAlias : endName;

        StringBuilder b = new StringBuilder();
        b.append(indent(indent));

        Source startBlock = visibilityContext.getLeadingSource(startName);
        Source endBlock = visibilityContext.getLeadingSource(endName);

        List<String> lines = new ArrayList<>();

        Relation r =
                explicit != null
                        ? resolver.relationFor(
                                range, getSource(startName), getSource(endName), explicit)
                        : getRelation(range, startName, endName, crit, msg, right.getName());

        for (int i = 0; i < r.getStartColumns().size(); i++) {

            Expression leftExpr =
                    joinColumnExpression(
                            startName,
                            explicit != null ? explicit.left().get(i) : null,
                            getRelationStartColumn(r, i),
                            firstQualifier);
            Expression rightExpr =
                    joinColumnExpression(
                            endName,
                            explicit != null ? explicit.right().get(i) : null,
                            getRelationEndColumn(r, i),
                            secondQualifier);
            TypeDescriptor leftType = resolveType(leftExpr);
            lines.add(
                    dialect.renderComparison(
                            this, leftExpr, leftType, "=", List.of(rightExpr), indent));
        }
        if (r.getCondition() != null) {
            if (startBlock != null || endBlock != null) {
                throw new RangeException(range, Message.of("relation.condition", r.getName()));
            }
            for (RelationCondition.Term t : RelationCondition.parse(r.getCondition()).terms()) {
                Expression leftExpr =
                        field(
                                t.left().start() ? firstQualifier : secondQualifier,
                                t.left().column());
                Expression rightExpr =
                        field(
                                t.right().start() ? firstQualifier : secondQualifier,
                                t.right().column());
                lines.add(
                        dialect.renderComparison(
                                this,
                                leftExpr,
                                resolveType(leftExpr),
                                t.op(),
                                List.of(rightExpr),
                                indent));
            }
        }
        b.append(
                lines.stream()
                        .collect(
                                Collectors.joining(
                                        SqlRenderer.NL
                                                + Identifier.indent(indent - 1)
                                                + "AND"
                                                + SqlRenderer.NL
                                                + Identifier.indent(indent))));
        return b.toString();
    }

    private String getRelationEndColumn(Relation r, int i) {
        // Do not translate, Relation already has target language
        String column = r.getEndColumns().get(i);

        return column;
    }

    private String getRelationStartColumn(Relation r, int i) {
        return r.getStartColumns().get(i);
    }

    /** One side of a join: the column of an entity, or the one a block returns for it. */
    private Expression joinColumnExpression(
            String source, String written, String column, String qualifier) {
        if (visibilityContext.getLeadingSource(source) == null) {
            return field(qualifier, column);
        }
        BlockColumns columns = blockColumns();
        if (written != null && columns.returns(source, written)) {
            return field(qualifier, written);
        }
        return field(
                qualifier,
                columns.nameOf(source, column)
                        .orElseThrow(
                                () ->
                                        new KorykiaiException(
                                                "missing joinColumn: " + column + " " + source)));
    }

    private BlockColumns blockColumns() {
        return new BlockColumns(resolver, visibilityContext::getBlock);
    }

    private static Expression field(String qualifier, String name) {
        Field f = new Field();
        f.setAlias(qualifier);
        f.setName(name);
        Expression e = new Expression();
        e.setField(f);
        return e;
    }

    private String toSql(Source source, Field field) {
        return blockColumns().sqlName(source.getName(), field.getName());
    }

    public String toSql(List<Expression> expression, int indent) {
        return expression.stream().map(e -> toSql(e, indent)).collect(Collectors.joining(", "));
    }

    public String toSql(Window window, int indent) {
        if (window == null) {
            return "";
        }
        StringBuilder b = new StringBuilder();

        b.append(" OVER (");

        if (!window.getPartition().isEmpty()) {
            b.append("PARTITION BY " + toSql(window.getPartition(), indent));
        }

        if (!window.getOrder().isEmpty()) {
            b.append(" ORDER BY ");
            List<String> keys = new ArrayList<>();
            for (Expression e : window.getOrder()) {
                // the direction is said of the last one
                boolean last = keys.size() == window.getOrder().size() - 1;
                keys.add(
                        orderItem(
                                toSql(e, indent),
                                e,
                                last ? window.isOrderDesc() : null,
                                last && window.isNullsFirst()));
            }
            b.append(String.join(", ", keys));
        }

        if (window.getLower() != null) {
            b.append(" ROWS BETWEEN ");
            b.append(toSql(window.getLower()));
            b.append(" AND ");
            b.append(toSql(window.getUpper()));
        }

        b.append(")");
        return b.toString();
    }

    private String toSql(Limit limit) {
        return (limit.isCounted() ? limit.getNum() + " " : "") + limit.getName();
    }

    /**
     * The arguments of the function being rendered that are read as the scalar they hold when they
     * are JSON: a number or a text is wanted, and a JSON string is its text without quotes.
     */
    private final java.util.Set<Expression> jsonScalarArguments =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /**
     * The function that reads each of those arguments ({@code to_double}, {@code to_integer} ...):
     * what the scalar is wanted as can decide how a dialect fetches it.
     */
    private final java.util.Map<Expression, String> jsonScalarReaders =
            new java.util.IdentityHashMap<>();

    public String withJsonScalarArguments(
            java.util.List<Expression> arguments,
            String reader,
            java.util.function.Supplier<String> body) {
        java.util.List<Expression> added = new java.util.ArrayList<>();
        for (Expression argument : arguments) {
            if (jsonScalarArguments.add(argument)) {
                added.add(argument);
                if (reader != null) {
                    jsonScalarReaders.put(argument, reader);
                }
            }
        }
        try {
            return body.get();
        } finally {
            jsonScalarArguments.removeAll(added);
            added.forEach(jsonScalarReaders::remove);
        }
    }

    /**
     * Selections whose scalar the catalog declares inside a JSON column ({@code t.doc@n} with
     * {@code .n: INTEGER}) and that are being rendered as the cast the declaration implies.
     */
    private final java.util.Set<Expression> declaredScalars =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /**
     * The conversion function a selection needs when it reaches a scalar the catalog declares
     * inside JSON: the dialect reads the JSON scalar and casts it, so the value takes part in
     * comparisons and aggregates like any column. Null for every other selection.
     */
    private String declaredJsonScalar(Expression expression) {
        if (declaredScalars.contains(expression)) {
            return null;
        }
        TypeDescriptor type;
        TypeDescriptor baseType;
        try {
            type = resolveType(expression);
            baseType = resolveType(expression.getSelection().getBase());
        } catch (RuntimeException unresolved) {
            return null;
        }
        if (type == null
                || baseType == null
                || !CoreTypeFamily.JSON.equals(baseType.getTypeFamily())
                || baseType.shape() == null
                || CoreTypeFamily.JSON.equals(type.getTypeFamily())) {
            return null;
        }
        if (CoreTypeFamily.BOOLEAN.equals(type.getTypeFamily())) {
            return "json_boolean";
        } else if (CoreTypeFamily.INTEGER.equals(type.getTypeFamily())) {
            return "to_integer";
        } else if (CoreTypeFamily.FLOAT.equals(type.getTypeFamily())) {
            return "to_double";
        } else if (CoreTypeFamily.DECIMAL.equals(type.getTypeFamily())) {
            return "to_decimal";
        } else if (CoreTypeFamily.TEXT.equals(type.getTypeFamily())) {
            return "to_text";
        }
        return null;
    }

    private static boolean castDecimal(String function) {
        return "to_decimal".equals(function);
    }

    private static Expression numberExpression(int number) {
        Expression e = new Expression();
        e.setNumber(java.math.BigInteger.valueOf(number));
        return e;
    }

    private String jsonScalarSql(Expression expression, int indent) {
        return jsonScalarSql(expression, indent, null);
    }

    private String jsonScalarSql(Expression expression, int indent, String reader) {
        boolean declared =
                declaredScalars.contains(expression)
                        || (expression.getSelection() != null
                                && declaredJsonScalar(expression) != null);
        TypeDescriptor type = null;
        try {
            type = resolveType(expression);
        } catch (RuntimeException unresolved) {
        }
        if (!declared && (type == null || !CoreTypeFamily.JSON.equals(type.getTypeFamily()))) {
            return null;
        }
        if (expression.getSelection() != null) {
            Expression base = expression.getSelection().getBase();
            TypeDescriptor baseType = resolveType(base);
            // a chain that is JSON from its base on is one path, and the dialect may fetch the
            // scalar at the end of it in one step; one that gets to JSON through a struct or a map
            // is read as a scalar afterwards
            if (baseType != null && CoreTypeFamily.JSON.equals(baseType.getTypeFamily())) {
                return dialect.selectionScalar(
                        toSql(base, indent),
                        baseType,
                        ai.koryki.iql.typing.Selectors.jsonKeys(
                                baseType, expression.getSelection().getSelectors()),
                        reader);
            }
        }
        return dialect.jsonScalar(toSqlUnparenthesized(expression, indent), reader);
    }

    public String toSql(Expression expression, int indent) {
        String sql = toSqlAsWritten(expression, indent);
        if (!modelZoneArguments.isEmpty() && modelZoneArguments.contains(expression)) {
            return modelZoneMaterialized(sql, expression);
        }
        return sql;
    }

    private String toSqlAsWritten(Expression expression, int indent) {
        if (jsonScalarArguments.remove(expression)) {
            String scalar = jsonScalarSql(expression, indent, jsonScalarReaders.get(expression));
            if (scalar != null) {
                return scalar;
            }
        }
        if (expression.isParenthesized()) {
            return "(" + toSqlUnparenthesized(expression, indent) + ")";
        }
        return toSqlUnparenthesized(expression, indent);
    }

    private String toSqlUnparenthesized(Expression expression, int indent) {
        if (expression.getSelect() != null) {

            StringBuilder b = new StringBuilder();
            b.append("(" + SqlRenderer.NL);

            SqlSelectRenderer s2s = subSelect(iqlToContext, expression.getSelect());

            b.append(s2s.toSql(expression.getSelect(), indent + 2));
            b.append(indent(indent + 1) + ")");

            return b.toString();
        } else if (expression.getFunction() != null) {
            return toSql(expression.getFunction(), indent);
        } else if (expression.getText() != null) {
            return dialect.textLiteral(Literals.text(expression.getText()));
        } else if (expression.getNumber() != null) {
            return Literals.number(expression.getNumber());
        } else if (expression.getLocalDate() != null) {
            return dateExpression(expression);
        } else if (expression.getLocalDateTime() != null) {
            return timestampExpression(expression);
        } else if (expression.getLocalTime() != null) {
            return timeExpression(expression);
        } else if (expression.getDuration() != null) {
            return dialect.durationLiteral(expression.getDuration());
        } else if (expression.getField() != null) {
            String col = toSql(expression.getField(), indent);
            return wallClockWrapped(col, expression);
        } else if (expression.isNull()) {
            return "NULL";
        } else if (expression.getBool() != null) {
            return dialect.booleanLiteral(expression.getBool());
        } else if (expression.getLogical() != null) {
            return toSqlInline(expression.getLogical(), indent);
        } else if (expression.getSelection() != null) {
            Expression base = expression.getSelection().getBase();
            String cast = declaredJsonScalar(expression);
            if ("json_boolean".equals(cast)) {
                // not to_boolean, which reads a number: the dialect says how JSON true is read
                declaredScalars.add(expression);
                try {
                    return dialect.jsonBoolean(jsonScalarSql(expression, indent));
                } finally {
                    declaredScalars.remove(expression);
                }
            }
            if ("to_text".equals(cast)) {
                // a text is the scalar itself: a cast of the JSON would keep the quotes of a string
                declaredScalars.add(expression);
                try {
                    return jsonScalarSql(expression, indent);
                } finally {
                    declaredScalars.remove(expression);
                }
            }
            if (cast != null) {
                Function call = new Function();
                call.setFunc(cast);
                call.getArguments().add(expression);
                if (castDecimal(cast)) {
                    call.getArguments().add(numberExpression(38));
                    call.getArguments().add(numberExpression(10));
                }
                Expression wrapper = new Expression();
                wrapper.setFunction(call);
                declaredScalars.add(expression);
                try {
                    return toSql(wrapper, indent);
                } finally {
                    declaredScalars.remove(expression);
                }
            }
            TypeDescriptor baseType = resolveType(base);
            String selected =
                    dialect.selection(
                            toSql(base, indent),
                            baseType,
                            ai.koryki.iql.typing.Selectors.jsonKeys(
                                    baseType, expression.getSelection().getSelectors()));
            TypeDescriptor type = resolveType(expression);
            if (baseType != null
                    && CoreTypeFamily.JSON.equals(baseType.getTypeFamily())
                    && type != null
                    && CoreTypeFamily.ARRAY.equals(type.getTypeFamily())) {
                return dialect.jsonList(selected, type.element());
            }
            return selected;
        } else if (expression.getLambda() != null) {
            return lambdaSql(expression, indent);
        } else if (expression.getParameter() != null) {
            return parameterSql(expression.getParameter());
        } else if (expression.getIdentity() != null) {
            throw new KorykiaiException("identity is not allowed here");
        } else {
            throw new KorykiaiException("can't render empty expression");
        }
    }

    private String toSqlInline(LogicalExpression logical, int indent) {
        // a boolean that is a value (an argument of if, a column): there an unknown is not a false
        unknownMatters++;
        try {
            return toSqlInlineUnguarded(logical, indent);
        } finally {
            unknownMatters--;
        }
    }

    private String toSqlInlineUnguarded(LogicalExpression logical, int indent) {
        if (logical.isNot()) {
            return "NOT (" + toSqlInline(logical.getChildren().get(0), indent) + ")";
        }
        if (logical.isValue()) {
            return toSql((Source) null, logical.getUnaryRelationalExpression(), indent);
        }
        String op = " " + logical.getType().name() + " ";
        return "("
                + logical.getChildren().stream()
                        .map(c -> toSqlInline(c, indent))
                        .collect(Collectors.joining(op))
                + ")";
    }

    protected String timeExpression(Expression expression) {
        return dialect.timeLiteral(expression.getLocalTime());
    }

    protected String timestampExpression(Expression expression) {
        return dialect.timestampLiteral(expression.getLocalDateTime());
    }

    protected String dateExpression(Expression expression) {
        return dialect.dateLiteral(expression.getLocalDate());
    }

    protected String toSql(Field field, int indent) {
        StringBuilder b = new StringBuilder();
        if (field.getAlias() != null) {
            b.append(normal(field.getAlias())).append(".");
        }

        Source source = visibilityContext.getSource(field.getAlias());
        if (source == null) {
            throw new KorykiaiException(
                    "unknown source alias '" + field.getAlias() + "' for field " + field.getName());
        }
        if (source.getCall() != null) {
            return unnestColumn(source, field);
        }

        b.append(normal(toSql(source, field)));
        return b.toString();
    }

    private ai.koryki.iql.typing.RowType rowsOf(Source source) {
        ai.koryki.iql.typing.RowType rows = visibilityContext.rowsOf(source);
        if (rows == null) {
            throw new KorykiaiException(
                    "the rows of '" + source.getAlias() + "' are not known: its list has no type");
        }
        return rows;
    }

    /**
     * The join that makes the list of a source into rows, as the dialect writes it. The list is
     * joined to the row it comes from by the list itself, which the database reads from the sources
     * to its left, so there is nothing to compare. The dialect takes the condition of an outer join
     * in its own way, since not every engine allows it in the ON.
     */
    private String unnestJoin(Join join, boolean underOptional, int indent) {
        Source source = join.getSource();
        ai.koryki.iql.typing.RowType rows = rowsOf(source);
        String list = toSql(source.getCall().getArguments().get(0), indent);
        boolean conditional = (join.isOptional() || underOptional) && source.getFilter() != null;
        String condition = conditional ? toSql(source, source.getFilter(), indent, false) : null;
        return dialect.unnestJoin(
                        join.isOptional(),
                        list,
                        rows.element(),
                        normal(source.getAlias()),
                        ordinalAliases.contains(source.getAlias()),
                        condition)
                + SqlRenderer.NL;
    }

    private String unnestColumn(Source source, Field field) {
        ai.koryki.iql.typing.RowType rows = rowsOf(source);
        String column = ai.koryki.iql.typing.UnnestRows.column(rows.element(), field.getName());
        if (column == null) {
            throw new KorykiaiException(
                    "unknown column '"
                            + field.getName()
                            + "' on the rows of '"
                            + source.getAlias()
                            + "'");
        }
        return dialect.unnestColumn(normal(source.getAlias()), rows.element(), column);
    }

    // One resolver per renderer: fixed (resolver, visibility, functions) scope, with its own
    // identity memo. Subselects get their own renderer (subSelect()), hence their own resolver.
    private ExpressionTypeResolver typeResolver;

    /**
     * The lambdas being rendered, innermost first: the name each parameter has in the SQL and the
     * type it was given. A parameter is renamed {@code _l<depth>_<name>}, so that what the author
     * called it can never be an alias or a column of the query, which is what a bare {@code p}
     * would be taken for inside a lambda.
     */
    private final java.util.Deque<LambdaScope> lambdaScopes = new java.util.ArrayDeque<>();

    private static final class LambdaScope {
        private final java.util.Map<String, String> names;
        private final java.util.Map<String, TypeDescriptor> types;

        private boolean reachesOut;

        LambdaScope(
                java.util.Map<String, String> names, java.util.Map<String, TypeDescriptor> types) {
            this.names = names;
            this.types = types;
        }

        java.util.Map<String, String> names() {
            return names;
        }

        java.util.Map<String, TypeDescriptor> types() {
            return types;
        }
    }

    private ExpressionTypeResolver typeResolver() {
        if (typeResolver == null) {
            typeResolver =
                    new ExpressionTypeResolver(resolver, visibilityContext, functionRenderer);
        }
        // the scopes from the outside in: an inner parameter hides an outer one of its name
        java.util.Map<String, TypeDescriptor> parameters = new java.util.LinkedHashMap<>();
        lambdaScopes.descendingIterator().forEachRemaining(s -> parameters.putAll(s.types()));
        return typeResolver.withParameters(parameters);
    }

    public TypeDescriptor resolveType(Expression expression) {
        return typeResolver().resolve(expression);
    }

    private String lambdaSql(Expression expression, int indent) {
        return lambda(expression, indent, dialect::lambda);
    }

    /**
     * What the calls rendered so far made of their lambdas, by lambda: the types of the parameters
     * and of the body. Kept here and not on the query model, which stays what was written.
     */
    private final java.util.Map<ai.koryki.iql.query.Lambda, ai.koryki.iql.typing.LambdaTyping>
            lambdaTypings = new java.util.IdentityHashMap<>();

    public TypeDescriptor lambdaBodyType(Expression lambda) {
        ai.koryki.iql.typing.LambdaTyping typing = lambdaTypings.get(lambda.getLambda());
        return typing != null ? typing.bodyType() : null;
    }

    public int lambdaDepth() {
        return lambdaScopes.size();
    }

    public static String parameterName(int depth, String name) {
        return "_l" + depth + "_" + name;
    }

    /**
     * What a lambda parameter reads as in the SQL: a name where the dialect has lambdas, a column
     * of a derived table or an expression over one where it has not.
     */
    @FunctionalInterface
    public interface ParameterBinding {
        String sql(String parameter, int position, int depth);
    }

    /**
     * Renders a lambda argument with its parameters renamed and in scope, and lets the caller shape
     * the result from the new names and the SQL of the body. The dialect's own {@code x -> body} is
     * one such shape; a dialect without lambda expressions builds a subquery from the same two
     * pieces.
     */
    public String lambda(
            Expression expression,
            int indent,
            java.util.function.BiFunction<java.util.List<String>, String, String> shape) {
        return lambda(
                expression, indent, (name, position, depth) -> parameterName(depth, name), shape);
    }

    /**
     * As {@link #lambda(Expression, int, java.util.function.BiFunction)}, with the SQL of each
     * parameter chosen by the caller: a dialect that cannot name a parameter binds it to a column
     * or to an expression, and the body is rendered with that, so no text has to be replaced in it
     * afterwards. The shape receives the bound SQL of the parameters, in order.
     */
    public String lambda(
            Expression expression,
            int indent,
            ParameterBinding binding,
            java.util.function.BiFunction<java.util.List<String>, String, String> shape) {
        ai.koryki.iql.query.Lambda lambda = expression.getLambda();
        ai.koryki.iql.typing.LambdaTyping typing = lambdaTypings.get(lambda);
        if (typing == null || typing.parameterTypes() == null) {
            throw new KorykiaiException(
                    "the parameters of the lambda " + lambda.getParameters() + " have no types");
        }
        java.util.List<TypeDescriptor> types = typing.parameterTypes();
        int depth = lambdaScopes.size();
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        java.util.Map<String, TypeDescriptor> typed = new java.util.LinkedHashMap<>();
        for (int i = 0; i < lambda.getParameters().size(); i++) {
            String name = lambda.getParameters().get(i);
            names.put(name, binding.sql(name, i, depth));
            typed.put(name, types.get(i));
        }
        lambdaScopes.push(new LambdaScope(names, typed));
        try {
            return shape.apply(
                    new java.util.ArrayList<>(names.values()), toSql(lambda.getBody(), indent));
        } finally {
            lambdaScopes.pop();
        }
    }

    private String parameterSql(String name) {
        for (LambdaScope scope : lambdaScopes) {
            String renamed = scope.names().get(name);
            if (renamed != null) {
                // every lambda between the use and the one that declares it reaches outside itself
                for (LambdaScope inner : lambdaScopes) {
                    if (inner == scope) {
                        break;
                    }
                    inner.reachesOut = true;
                }
                return renamed;
            }
        }
        throw new KorykiaiException("lambda parameter " + name + " is not in scope");
    }

    /**
     * Whether the lambda being rendered uses a parameter of a lambda around it. Asked from the
     * shape of {@link #lambda}, when the body has been rendered: a dialect whose lambdas cannot see
     * the ones around them refuses it there.
     */
    public boolean lambdaReachesOut() {
        return lambdaScopes.peek().reachesOut;
    }

    /**
     * If {@code fieldExpr} is a wall-clock(zone) column, wrap its rendered SQL in the dialect's
     * declared-zone → model-zone conversion (docs/TEMPORAL.md). Applied wherever a column is
     * rendered, so a bare column, an arithmetic operand and a comparison operand all carry the
     * model-zone value (the conversion is SQL-side and precedes any arithmetic). Best-effort: an
     * un-typable field is bare.
     */
    private String wallClockWrapped(String columnSql, Expression fieldExpr) {
        TypeDescriptor t;
        try {
            t = resolveType(fieldExpr);
        } catch (RuntimeException unresolved) {
            return columnSql;
        }
        if (t != null && t.getTypeEncoding() instanceof WallClockEncoding wc) {
            if (wc.getZone().normalized().equals(modelZone.normalized())) {
                // already the model zone's wall-clock: converting it from the zone to itself is
                // the identity, but only where the hour exists and is not repeated
                return columnSql;
            }
            return dialect.wallClockToModelZone(columnSql, wc, modelZone);
        }
        return columnSql;
    }

    /**
     * The arguments of a function that reads a date or a timestamp, while that function is being
     * rendered. Identity-keyed, like {@link #declaredScalars}: the same column may appear elsewhere
     * in the query — selected bare, compared, aggregated — where it stays the point in time it is
     * stored as.
     */
    private final java.util.Set<Expression> modelZoneArguments =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /**
     * Renders the call that {@code body} produces with {@code arguments} that are {@code INSTANT}
     * or {@code EPOCH} values brought to a model-zone TIMESTAMP first. Both are a point in time;
     * {@code hour(c.ts)} or {@code date(c.ts)} means the hour or day of that instant in the model
     * zone. Handed the raw value the engine would read an {@code INSTANT} in whatever zone the
     * value or the session carries (an engine without a session zone, SQL Server, in the zone the
     * value was stored with), and reject an {@code EPOCH} integer outright ({@code No function
     * matches 'hour(BIGINT)'}). Only the arguments themselves, not what is inside them.
     */
    public String withModelZoneArguments(
            java.util.List<Expression> arguments, java.util.function.Supplier<String> body) {
        java.util.List<Expression> added = new java.util.ArrayList<>();
        for (Expression argument : arguments) {
            if (modelZoneArguments.add(argument)) {
                added.add(argument);
            }
        }
        try {
            return body.get();
        } finally {
            modelZoneArguments.removeAll(added);
        }
    }

    private String modelZoneMaterialized(String sql, Expression expression) {
        TypeDescriptor t = resolveType(expression);
        return t == null ? sql : dialect.materializeInstantLeft(sql, t, modelZone);
    }

    public String toSqlPredicate(Expression expression, int indent) {
        if (expression.getFunction() != null) {
            String sql = functionRenderer.predicate(this, expression.getFunction(), indent);
            if (sql != null) return sql;
        }
        return toSql(expression, indent);
    }

    protected String toSql(Function function, int indent) {
        // the lambdas of the call learn the types of their parameters before they are rendered
        java.util.List<Expression> arguments = function.getArguments();
        typeResolver()
                .bindLambdas(function)
                .forEach((i, typing) -> lambdaTypings.put(arguments.get(i).getLambda(), typing));
        String sql = functionRenderer.function(this, function, indent);
        return sql;
    }

    private String normal(String text) {
        return dialect.renderIdentifier(identifier, text);
    }

    private String indent(int l) {
        return Identifier.indent(l);
    }

    protected String getSource(String source) {
        if (resolver.isEntity(source)) {
            return source;
        }

        return blockColumns()
                .entity(source)
                .orElseThrow(() -> new KorykiaiException("can't find source: " + source));
    }

    protected Relation getRelation(
            Range range, String startName, String endName, String crit, String msg, String right) {
        String startSource = getSource(startName);
        String endSource = getSource(endName);

        Optional<Relation> o =
                resolver.findRelation(
                        range,
                        Identifier.normal(Identifier.lowercase, startSource),
                        Identifier.normal(Identifier.lowercase, endSource),
                        crit);

        if (o.isEmpty()) {
            throw new RangeException(range, msg + " " + crit + " " + right);
        }
        Relation r = o.get();
        return r;
    }

    public IQLVisibilityContext getVisibilityContext() {
        return visibilityContext;
    }

    public LinkResolver getResolver() {
        return resolver;
    }

    public Identifier getIdentifier() {
        return identifier;
    }

    public SqlDialect getDialect() {
        return dialect;
    }
}
