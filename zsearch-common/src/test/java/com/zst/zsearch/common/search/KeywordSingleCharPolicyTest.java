package com.zst.zsearch.common.search;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeywordSingleCharPolicyTest {

    @AfterEach
    void resetPolicy() {
        KeywordSingleCharPolicy.resetToDefault();
    }

    @Test
    void rejectsDefaultStopChar() {
        KeywordSingleCharPolicy.Violation violation = KeywordSingleCharPolicy.findViolation(
                SearchExpressionParser.parse("的"));

        assertThat(violation).isNotNull();
        assertThat(violation.charValue()).isEqualTo("的");
        assertThatThrownBy(() -> KeywordSingleCharPolicy.validate(SearchExpressionParser.parse("的")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("无检索意义");
    }

    @Test
    void allowsMeaningfulSingleChar() {
        assertThat(KeywordSingleCharPolicy.findViolation(SearchExpressionParser.parse("股"))).isNull();
    }

    @Test
    void allowsMultiCharTerm() {
        assertThat(KeywordSingleCharPolicy.findViolation(SearchExpressionParser.parse("深圳"))).isNull();
    }

    @Test
    void rejectsStopCharInsideExpression() {
        KeywordSingleCharPolicy.Violation violation = KeywordSingleCharPolicy.findViolation(
                SearchExpressionParser.parse("深圳+的"));

        assertThat(violation).isNotNull();
        assertThat(violation.charValue()).isEqualTo("的");
    }

    @Test
    void rejectsEscapedStopChar() {
        KeywordSingleCharPolicy.Violation violation = KeywordSingleCharPolicy.findViolation(
                SearchExpressionParser.parse("\\的"));

        assertThat(violation).isNotNull();
        assertThat(violation.charValue()).isEqualTo("的");
    }

    @Test
    void rejectsNonLetterSingleChar() {
        KeywordSingleCharPolicy.Violation violation = KeywordSingleCharPolicy.findViolation(
                SearchExpressionParser.parse("\\!"));

        assertThat(violation).isNotNull();
        assertThat(violation.charValue()).isEqualTo("!");
    }

    @Test
    void usesUpdatedStopChars() {
        KeywordSingleCharPolicy.updateStopChars(Set.of("股"));

        assertThat(KeywordSingleCharPolicy.findViolation(SearchExpressionParser.parse("股"))).isNotNull();
        assertThat(KeywordSingleCharPolicy.findViolation(SearchExpressionParser.parse("的"))).isNull();
    }
}
