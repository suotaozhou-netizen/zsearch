package com.zst.zsearch.common.enrich;

import com.zst.zsearch.common.model.ArticleIndexDocument;
import com.zst.zsearch.common.model.RawArticle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AddressEnricherTest {

    private final AddressEnricher enricher = new AddressEnricher();

    @Test
    void extractsAndMergesAdjacentPlaces() {
        RawArticle raw = new RawArticle();
        raw.setTitle("深圳南山区发生火灾");
        raw.setText("广州天河区也受到明显影响");

        ArticleIndexDocument document = new ArticleIndexDocument();
        enricher.enrich(raw, document);

        assertThat(document.getAddress())
                .contains("深圳南山区", "深圳", "南山区", "广州天河区", "广州", "天河区");
    }

    @Test
    void keepsCollectedAddressAndDeduplicates() {
        RawArticle raw = new RawArticle();
        raw.setAddress(List.of("深圳市"));
        raw.setTitle("深圳南山区发生火灾");

        ArticleIndexDocument document = new ArticleIndexDocument();
        document.setAddress(List.of("深圳市"));

        enricher.enrich(raw, document);

        assertThat(document.getAddress()).contains("深圳市", "深圳南山区", "深圳", "南山区");
        assertThat(document.getAddress().stream().filter("深圳市"::equals)).hasSize(1);
    }

    @Test
    void ignoresStopWordsAndShortText() {
        RawArticle raw = new RawArticle();
        raw.setTitle("全国范围内开展排查");

        ArticleIndexDocument document = new ArticleIndexDocument();
        enricher.enrich(raw, document);

        assertThat(document.getAddress()).doesNotContain("全国");
    }
}
