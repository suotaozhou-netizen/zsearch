package com.zst.zsearch.common.tagging;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TaggingTermsTest {

    @Test
    void parsesPipeSeparatedTerms() {
        List<String> terms = TaggingTerms.parse(" 园山街道 | 龙岗园山 |龙岗园山 ");
        assertThat(terms).containsExactly("园山街道", "龙岗园山");
    }

    @Test
    void flattensGroupedOrExpression() {
        assertThat(TaggingTerms.parse("(园山街道|龙岗)|坪地")).containsExactly("园山街道", "龙岗", "坪地");
    }

    @Test
    void normalizesTraditionalTerms() {
        assertThat(TaggingTerms.parse("臺灣|臺灣省")).containsExactly("台湾", "台湾省");
    }

    @Test
    void rejectsAndAndNearExpressions() {
        assertThatThrownBy(() -> TaggingTerms.parse("园山街道+龙岗"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TaggingTerms.parse("园山街道*龙岗"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsEmptyTerm() {
        assertThatThrownBy(() -> TaggingTerms.parse("园山街道||龙岗"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
