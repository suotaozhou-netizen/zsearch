package com.zst.zsearch.common.text;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TextNormalizerTest {

    @Test
    void normalizesWidthWhitespaceAndCase() {
        assertThat(TextNormalizer.normalize("ＡＢＣ　１２３")).isEqualTo("abc 123");
    }

    @Test
    void convertsTraditionalChinese() {
        assertThat(TextNormalizer.normalize("臺灣地區發生火災")).isEqualTo("台湾地区发生火灾");
    }

    @Test
    void removesInvisibleCharacters() {
        assertThat(TextNormalizer.normalize("深\u200B圳")).isEqualTo("深圳");
    }

    @Test
    void toSimplifiedKeepsOriginalFormatting() {
        assertThat(TextNormalizer.toSimplified("臺灣 ABC\n第二行"))
                .isEqualTo("台湾 ABC\n第二行");
    }

    @Test
    void handlesNullAndEmpty() {
        assertThat(TextNormalizer.normalize(null)).isNull();
        assertThat(TextNormalizer.toSimplified(null)).isNull();
        assertThat(TextNormalizer.toSimplified("")).isEmpty();
    }
}
