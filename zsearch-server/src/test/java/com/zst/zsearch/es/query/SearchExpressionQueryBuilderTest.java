package com.zst.zsearch.es.query;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.zst.zsearch.common.search.SearchExpressionParser;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SearchExpressionQueryBuilderTest {

    @Test
    void buildsMustForAnd() {
        String json = build("深圳+男生", 5);

        assertThat(json).contains("\"must\"");
    }

    @Test
    void buildsShouldForOr() {
        String json = build("深圳|男生", 5);

        assertThat(json).contains("\"should\"");
        assertThat(json).contains("minimum_should_match");
    }

    @Test
    void buildsNestedBoolForMixedExpression() {
        String json = build("深圳+(男生|男性)", 5);

        assertThat(json).contains("\"must\"");
        assertThat(json).contains("\"should\"");
    }

    @Test
    void buildsIntervalsForNear() {
        String json = build("深圳*男生", 5);

        assertThat(json).contains("\"intervals\"");
        assertThat(json).contains("\"all_content\"");
        assertThat(json).contains("\"all_of\"");
        assertThat(json).contains("\"max_gaps\"");
        assertThat(json).contains("\"ordered\"");
    }

    @Test
    void searchesAllContentForTwoChars() {
        String json = build("深圳", 5);

        assertThat(json)
                .contains("\"term\"")
                .contains("\"all_content\"")
                .doesNotContain("title.ngram")
                .doesNotContain("text.ngram")
                .doesNotContain("^");
    }

    @Test
    void defaultsToLooseNgramTokenRecall() {
        String json = build("深圳男生", 7);

        assertThat(json)
                .contains("\"type\":\"best_fields\"")
                .contains("\"operator\":\"or\"")
                .contains("\"minimum_should_match\":\"2\"")
                .doesNotContain("\"slop\"")
                .doesNotContain("text^2.0");
    }

    @Test
    void preciseUsesNgramPhrase() {
        Query query = SearchExpressionQueryBuilder.build(
                SearchExpressionParser.parse("深圳男生"), 7,
                EsSearchScope.FULL_TEXT, KeywordMatchMode.PRECISE);

        assertThat(query.toString())
                .contains("\"type\":\"phrase\"")
                .contains("\"slop\":0")
                .doesNotContain("best_fields")
                .doesNotContain("\"filter\"")
                .doesNotContain("text^2.0");
    }

    @Test
    void singleCharUsesSingleFieldsInBothModes() {
        for (KeywordMatchMode mode : KeywordMatchMode.values()) {
            String json = SearchExpressionQueryBuilder.build(
                    SearchExpressionParser.parse("深"), 7, EsSearchScope.FULL_TEXT, mode).toString();

            assertThat(json)
                    .contains("\"term\"")
                    .contains("all_content.single")
                    .doesNotContain(".ngram");
        }
    }

    @Test
    void twoCharsUsesTermInBothModes() {
        for (KeywordMatchMode mode : KeywordMatchMode.values()) {
            String json = SearchExpressionQueryBuilder.build(
                    SearchExpressionParser.parse("深圳"), 7, EsSearchScope.FULL_TEXT, mode).toString();

            assertThat(json)
                    .contains("\"term\"")
                    .contains("all_content")
                    .doesNotContain("multi_match");
        }
    }

    @Test
    void nameScopeUsesNgramTokenRecall() {
        String json = SearchExpressionQueryBuilder.build(
                SearchExpressionParser.parse("深圳男生"), 7,
                EsSearchScope.NAME, KeywordMatchMode.LOOSE).toString();

        assertThat(json)
                .contains("\"name\"")
                .contains("best_fields")
                .contains("\"operator\":\"or\"");
    }

    @Test
    void convertsTraditionalQueryTerms() {
        String json = build("臺灣", 7);

        assertThat(json).contains("台湾").doesNotContain("臺灣");
    }

    @Test
    void usesSevenAsDefaultNearSlop() {
        assertThat(SearchExpressionQueryBuilder.DEFAULT_NEAR_SLOP).isEqualTo(7);
    }

    @Test
    void buildsTitleScopeWithTitleFields() {
        Query query = SearchExpressionQueryBuilder.build(
                SearchExpressionParser.parse("深圳"), 7, EsSearchScope.TITLE);

        assertThat(query.toString())
                .contains("title.ngram")
                .doesNotContain("title^3.0")
                .doesNotContain("text");
    }

    @Test
    void rejectsNearForKeywordScope() {
        assertThatThrownBy(() -> SearchExpressionQueryBuilder.build(
                SearchExpressionParser.parse("深圳*男生"), 7, EsSearchScope.SOURCE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("邻近");
    }

    @Test
    void acceptsZeroNearSlop() {
        String json = build("深圳*男生", 0);

        assertThat(json).contains("\"max_gaps\"");
    }

    @Test
    void rejectsInvalidNearSlop() {
        assertThatThrownBy(() -> build("深圳*男生", SearchExpressionQueryBuilder.MAX_NEAR_SLOP + 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nearSlop");
    }

    private String build(String expression, int nearSlop) {
        Query query = SearchExpressionQueryBuilder.build(
                SearchExpressionParser.parse(expression),
                nearSlop
        );
        return query.toString();
    }
}
