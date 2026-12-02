package com.zst.zsearch.es.query;

import co.elastic.clients.elasticsearch._types.query_dsl.Intervals;
import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType;
import com.zst.zsearch.common.search.SearchExpressionParser.And;
import com.zst.zsearch.common.search.SearchExpressionParser.Near;
import com.zst.zsearch.common.search.SearchExpressionParser.Node;
import com.zst.zsearch.common.search.SearchExpressionParser.Or;
import com.zst.zsearch.common.search.SearchExpressionParser.Term;
import com.zst.zsearch.common.text.TextNormalizer;

import java.util.ArrayList;
import java.util.List;

public final class SearchExpressionQueryBuilder {

    public static final int DEFAULT_NEAR_SLOP = 7;
    public static final int MAX_NEAR_SLOP = 20;

    private SearchExpressionQueryBuilder() {
    }

    public static Query build(Node node, int nearSlop) {
        return build(node, nearSlop, EsSearchScope.FULL_TEXT, KeywordMatchMode.from(null));
    }

    public static Query build(Node node, int nearSlop, EsSearchScope scope) {
        return build(node, nearSlop, scope, KeywordMatchMode.from(null));
    }

    public static Query build(Node node, int nearSlop, EsSearchScope scope, KeywordMatchMode matchMode) {
        if (node == null) {
            throw new IllegalArgumentException("表达式节点不能为空");
        }
        if (scope == null) {
            throw new IllegalArgumentException("搜索方式不能为空");
        }
        if (nearSlop < 0 || nearSlop > MAX_NEAR_SLOP) {
            throw new IllegalArgumentException("nearSlop 必须在 0 到 " + MAX_NEAR_SLOP + " 之间");
        }
        return buildNode(node, nearSlop, scope,
                matchMode == null ? KeywordMatchMode.from(null) : matchMode);
    }

    private static Query buildNode(Node node, int nearSlop, EsSearchScope scope,
                                   KeywordMatchMode matchMode) {
        if (node instanceof Term term) {
            return termQuery(term.value(), scope, matchMode);
        }
        if (node instanceof And) {
            List<Query> clauses = new ArrayList<>();
            collectClauses(node, And.class, nearSlop, scope, matchMode, clauses);
            return Query.of(query -> query.bool(bool -> bool.must(clauses)));
        }
        if (node instanceof Or) {
            List<Query> clauses = new ArrayList<>();
            collectClauses(node, Or.class, nearSlop, scope, matchMode, clauses);
            return Query.of(query -> query.bool(bool -> bool
                    .should(clauses)
                    .minimumShouldMatch("1")
            ));
        }
        if (node instanceof Near near) {
            return nearQuery(near, nearSlop, scope);
        }
        throw new IllegalArgumentException("不支持的表达式节点: " + node.getClass().getName());
    }

    private static Query termQuery(String raw, EsSearchScope scope, KeywordMatchMode matchMode) {
        String value = TextNormalizer.normalize(raw);
        if (value == null || value.isBlank()) {
            return Query.of(query -> query.matchNone(none -> none));
        }
        if (scope == EsSearchScope.SOURCE) {
            return Query.of(query -> query.term(term -> term
                    .field("source")
                    .value(value)
            ));
        }
        if (isSingleChar(value)) {
            return termAcrossFields(value, scope.getSingleFields());
        }
        if (isTwoChars(value)) {
            return termAcrossFields(value, scope.getRecallFields());
        }
        if (matchMode == KeywordMatchMode.PRECISE) {
            return phraseQuery(value, scope.getRecallFields());
        }
        return ngramTokenQuery(value, scope.getRecallFields());
    }

    private static Query termAcrossFields(String value, List<String> fields) {
        List<Query> clauses = new ArrayList<>();
        for (String field : fields) {
            String name = stripBoost(field);
            clauses.add(Query.of(query -> query.term(term -> term
                    .field(name)
                    .value(value)
            )));
        }
        if (clauses.isEmpty()) {
            return Query.of(query -> query.matchNone(none -> none));
        }
        if (clauses.size() == 1) {
            return clauses.get(0);
        }
        return Query.of(query -> query.bool(bool -> bool
                .should(clauses)
                .minimumShouldMatch("1")
        ));
    }

    // term 查询的字段名不支持 ^boost，截掉权重
    private static String stripBoost(String field) {
        int boostIndex = field.indexOf('^');
        return boostIndex < 0 ? field : field.substring(0, boostIndex);
    }

    private static Query ngramTokenQuery(String value, List<String> fields) {
        if (fields.isEmpty()) {
            return Query.of(query -> query.matchNone(none -> none));
        }
        int minimumShouldMatch = ngramMinimumShouldMatch(value);
        return Query.of(query -> query.multiMatch(multiMatch -> multiMatch
                .query(value)
                .fields(fields)
                .type(TextQueryType.BestFields)
                .operator(Operator.Or)
                .minimumShouldMatch(String.valueOf(minimumShouldMatch))
        ));
    }

    private static Query phraseQuery(String value, List<String> fields) {
        if (fields.isEmpty()) {
            return Query.of(query -> query.matchNone(none -> none));
        }
        return Query.of(query -> query.multiMatch(multiMatch -> multiMatch
                .query(value)
                .fields(fields)
                .type(TextQueryType.Phrase)
                .slop(0)
        ));
    }

    // ngram min_gram=2/max_gram=2 时，一个连续字母数字串的 token 数约为长度-1；
    // 允许缺失 1 个 bigram，用来容忍“深圳男生”与“深圳的男生”这类插入语。
    private static int ngramMinimumShouldMatch(String value) {
        int tokenCount = 0;
        int runLength = 0;
        for (int index = 0; index < value.length(); ) {
            int codePoint = value.codePointAt(index);
            index += Character.charCount(codePoint);
            if (Character.isLetterOrDigit(codePoint)) {
                runLength++;
            } else {
                tokenCount += Math.max(0, runLength - 1);
                runLength = 0;
            }
        }
        tokenCount += Math.max(0, runLength - 1);
        return Math.max(1, tokenCount - 1);
    }

    private static boolean isSingleChar(String value) {
        return value.codePointCount(0, value.length()) == 1;
    }

    private static boolean isTwoChars(String value) {
        return value.codePointCount(0, value.length()) == 2;
    }

    // 展平同运算符链，避免 500 个关键词形成 500 层嵌套 bool（ES 嵌套深度上限 20）
    private static void collectClauses(Node node, Class<?> operator, int nearSlop,
                                       EsSearchScope scope, KeywordMatchMode matchMode,
                                       List<Query> clauses) {
        if (operator == And.class && node instanceof And and) {
            collectClauses(and.left(), operator, nearSlop, scope, matchMode, clauses);
            collectClauses(and.right(), operator, nearSlop, scope, matchMode, clauses);
            return;
        }
        if (operator == Or.class && node instanceof Or or) {
            collectClauses(or.left(), operator, nearSlop, scope, matchMode, clauses);
            collectClauses(or.right(), operator, nearSlop, scope, matchMode, clauses);
            return;
        }
        clauses.add(buildNode(node, nearSlop, scope, matchMode));
    }

    private static Query nearQuery(Near near, int maxGaps, EsSearchScope scope) {
        List<String> values = near.terms().stream()
                .map(term -> TextNormalizer.normalize(term.value()))
                .filter(value -> value != null && !value.isBlank())
                .toList();
        if (values.isEmpty()) {
            return Query.of(query -> query.matchNone(none -> none));
        }
        boolean containsSingle = values.stream().anyMatch(SearchExpressionQueryBuilder::isSingleChar);
        String field = containsSingle ? scope.getNearSingleField() : scope.getNearField();
        if (field == null) {
            throw new IllegalArgumentException("当前搜索方式不支持邻近检索 *");
        }
        List<Intervals> intervals = values.stream()
                .map(term -> Intervals.of(interval -> interval.match(match -> match.query(term))))
                .toList();
        // 站点语义是“中间不超过 N 个字符”，ES intervals 按 token 间隔近似
        return Query.of(query -> query.intervals(intervalsQuery -> intervalsQuery
                .field(field)
                .allOf(allOf -> allOf
                        .ordered(false)
                        .maxGaps(maxGaps)
                        .intervals(intervals)
                )
        ));
    }
}
