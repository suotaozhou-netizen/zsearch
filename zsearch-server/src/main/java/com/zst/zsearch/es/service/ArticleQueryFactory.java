package com.zst.zsearch.es.service;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.json.JsonData;
import com.zst.zsearch.common.enums.ContentType;
import com.zst.zsearch.common.enums.InformationType;
import com.zst.zsearch.common.text.TextNormalizer;
import com.zst.zsearch.es.dto.ArticleFilterCondition;
import com.zst.zsearch.es.dto.ArticleSearchCondition;
import com.zst.zsearch.es.dto.ArticleSearchRequest;
import com.zst.zsearch.es.query.EsSearchScope;
import com.zst.zsearch.es.query.FieldTermFilter;
import com.zst.zsearch.es.query.KeywordMatchMode;
import com.zst.zsearch.es.query.SearchExpressionQueryBuilder;
import com.zst.zsearch.common.search.KeywordSingleCharPolicy;
import com.zst.zsearch.common.search.SearchExpressionParser;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

final class ArticleQueryFactory {

    private ArticleQueryFactory() {
    }

    static BoolQuery build(ArticleSearchRequest request) {
        BoolQuery.Builder bool = new BoolQuery.Builder();
        applyCondition(bool, request);

        ArticleSearchCondition secondary = request.getSecondary();
        if (secondary != null) {
            bool.must(q -> q.bool(buildCondition(secondary)));
        }
        return bool.build();
    }

    private static BoolQuery buildCondition(ArticleFilterCondition condition) {
        BoolQuery.Builder bool = new BoolQuery.Builder();
        applyCondition(bool, condition);
        return bool.build();
    }

    private static void applyCondition(BoolQuery.Builder bool, ArticleFilterCondition condition) {
        EsSearchScope scope;
        try {
            scope = EsSearchScope.from(condition.getSearchScope());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }

        int nearSlop = condition.getNearSlop() == null
                ? SearchExpressionQueryBuilder.DEFAULT_NEAR_SLOP
                : condition.getNearSlop();

        KeywordMatchMode matchMode = resolveMatchMode(condition.getMatchMode());

        if (StringUtils.hasText(condition.getKeywords())) {
            bool.must(buildQuery(parseKeywords(condition.getKeywords(), "关键词"), nearSlop, scope, matchMode));
        }
        if (StringUtils.hasText(condition.getExcludeKeywords())) {
            // 排除词保持精确，避免宽松召回扩大排除范围
            bool.mustNot(buildQuery(parseKeywords(condition.getExcludeKeywords(), "排除关键词"),
                    nearSlop, scope, KeywordMatchMode.PRECISE));
        }

        String start = trimToNull(condition.getStartTime());
        String end = trimToNull(condition.getEndTime());
        if (start != null || end != null) {
            bool.filter(f -> f.range(r -> {
                r.field("created_at");
                if (start != null) {
                    r.gte(JsonData.of(start));
                }
                if (end != null) {
                    r.lte(JsonData.of(end));
                }
                return r;
            }));
        }

        addTextTermsFilter(bool, "source", condition.getSources());
        addTermsFilter(bool, "siteId", condition.getSiteIds());
        addTextTermsFilter(bool, "emotion", condition.getEmotions());
        addIntegerTermsFilter(bool, "content_type", validateContentTypes(condition.getContentTypes()));
        addIntegerTermsFilter(bool, "information_type", validateInformationTypes(condition.getInformationTypes()));
        addTextTermsFilter(bool, "address", condition.getAddresses());
        if (condition.getFilters() != null) {
            for (FieldTermFilter filter : condition.getFilters()) {
                addTermsFilter(bool, filter.field(), filter.values());
            }
        }
    }

    private static SearchExpressionParser.Node parseKeywords(String keywords, String label) {
        SearchExpressionParser.Node node;
        try {
            node = SearchExpressionParser.parse(keywords);
        } catch (SearchExpressionParser.ParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + e.getMessage(), e);
        }
        try {
            KeywordSingleCharPolicy.validate(node);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + "：" + e.getMessage(), e);
        }
        return node;
    }

    private static KeywordMatchMode resolveMatchMode(String value) {
        try {
            return KeywordMatchMode.from(value);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }

    private static Query buildQuery(SearchExpressionParser.Node node, int nearSlop,
                                    EsSearchScope scope, KeywordMatchMode matchMode) {
        try {
            return SearchExpressionQueryBuilder.build(node, nearSlop, scope, matchMode);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }

    private static void addTermsFilter(BoolQuery.Builder bool, String field, List<String> values) {
        List<String> normalized = normalizeValues(values);
        if (normalized.isEmpty()) {
            return;
        }
        bool.filter(f -> f.terms(t -> t
                .field(field)
                .terms(tf -> tf.value(normalized.stream().map(FieldValue::of).toList()))
        ));
    }

    private static void addTextTermsFilter(BoolQuery.Builder bool, String field, List<String> values) {
        List<String> normalized = normalizeTextValues(values);
        if (normalized.isEmpty()) {
            return;
        }
        bool.filter(f -> f.terms(t -> t
                .field(field)
                .terms(tf -> tf.value(normalized.stream().map(FieldValue::of).toList()))
        ));
    }

    private static void addIntegerTermsFilter(BoolQuery.Builder bool, String field, List<Integer> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        bool.filter(f -> f.terms(t -> t
                .field(field)
                .terms(tf -> tf.value(values.stream()
                        .map(value -> FieldValue.of(value.longValue()))
                        .toList()))
        ));
    }

    private static List<Integer> validateContentTypes(List<Integer> values) {
        return validateCodes(values, "contentTypes", ContentType::fromCodeOrNull);
    }

    private static List<Integer> validateInformationTypes(List<Integer> values) {
        return validateCodes(values, "informationTypes", InformationType::fromCodeOrNull);
    }

    private static List<Integer> validateCodes(List<Integer> values,
                                               String label,
                                               java.util.function.IntFunction<?> resolver) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        List<Integer> normalized = values.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        for (Integer value : normalized) {
            if (resolver.apply(value) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "不支持的 " + label + ": " + value);
            }
        }
        return normalized;
    }

    private static List<String> normalizeValues(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
    }

    private static List<String> normalizeTextValues(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .map(TextNormalizer::normalize)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
