package com.zst.zsearch.common.enrich;

import com.zst.zsearch.common.model.ArticleIndexDocument;
import com.zst.zsearch.common.model.RawArticle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EnricherChainTest {

    private final EnricherChain chain = new EnricherChain();

    @Test
    void copiesFieldsAndComputesDerivedValues() {
        RawArticle raw = new RawArticle();
        raw.setTitle("某企业发生事故");
        raw.setText("现场发生火灾，造成 2 人死亡，引发大量投诉和质疑");
        raw.setSource("微博");
        raw.setSiteId("4");
        raw.setUserId("u-1");
        raw.setAvatar("https://img.example.com/avatar.jpg");
        raw.setImageList(List.of("https://img/1.jpg"));
        raw.setAddress(List.of(" 深圳市 ", "深圳市", "", "广州市"));
        raw.setRawVersion(1710000000000L);
        raw.setRepostCount(10L);
        raw.setCommentCount(20L);
        raw.setLikeCount(null);
        raw.setFollowerCount(5L);
        raw.setCollectCount(1L);

        ArticleIndexDocument document = chain.assemble("article-1", raw);

        assertThat(document.getId()).isEqualTo("article-1");
        assertThat(document.getTitle()).isEqualTo(raw.getTitle());
        assertThat(document.getSource()).isEqualTo("微博");
        assertThat(document.getSiteId()).isEqualTo("4");
        assertThat(document.getUserId()).isEqualTo("u-1");
        assertThat(document.getAvatar()).isEqualTo("https://img.example.com/avatar.jpg");
        assertThat(document.getImageList()).containsExactly("https://img/1.jpg");
        assertThat(document.getAddress()).containsExactly("深圳市", "广州市");
        assertThat(document.getContentType()).isEqualTo(2);
        assertThat(document.getInformationType()).isEqualTo(1);
        assertThat(document.getRawVersion()).isEqualTo(1710000000000L);
        assertThat(document.getTextLength()).isEqualTo(raw.getText().length());
        assertThat(document.getInteractionCount()).isEqualTo(36L);
        assertThat(document.getEmotion()).isEqualTo("负面");
    }

    @Test
    void keepsCollectedValues() {
        RawArticle raw = new RawArticle();
        raw.setTitle("普通新闻");
        raw.setText("这是一段足够长的正文");
        raw.setEmotion("正面");
        raw.setContentType(3);
        raw.setInformationType(2);

        ArticleIndexDocument document = chain.assemble("article-2", raw);

        assertThat(document.getEmotion()).isEqualTo("正面");
        assertThat(document.getContentType()).isEqualTo(3);
        assertThat(document.getInformationType()).isEqualTo(2);
    }

    @Test
    void convertsTraditionalFieldsBeforeIndexing() {
        RawArticle raw = new RawArticle();
        raw.setTitle("臺灣地區發生火災");
        raw.setText("臺北市民眾發現火災並投訴");
        raw.setName("陳先生");
        raw.setOcr("臺灣");
        raw.setAsr("發生火災");
        raw.setAddress(List.of("臺北市"));

        ArticleIndexDocument document = chain.assemble("article-trad", raw);

        assertThat(document.getTitle()).isEqualTo("台湾地区发生火灾");
        assertThat(document.getText()).isEqualTo("台北市民众发现火灾并投诉");
        assertThat(document.getName()).isEqualTo("陈先生");
        assertThat(document.getOcr()).isEqualTo("台湾");
        assertThat(document.getAsr()).isEqualTo("发生火灾");
        assertThat(document.getAddress()).contains("台北市");
    }

    @Test
    void derivesTextContentTypeWhenNoMedia() {
        RawArticle raw = new RawArticle();
        raw.setTitle("只有标题");

        ArticleIndexDocument document = chain.assemble("article-3", raw);

        assertThat(document.getContentType()).isEqualTo(1);
        assertThat(document.getInformationType()).isEqualTo(1);
        assertThat(document.getAddress()).isEmpty();
        assertThat(document.getTextLength()).isZero();
        assertThat(document.getInteractionCount()).isZero();
    }

    @Test
    void doesNotSetPipelineMetadata() {
        RawArticle raw = new RawArticle();
        raw.setTitle("标题");
        raw.setText("正文");

        ArticleIndexDocument document = chain.assemble("article-4", raw);

        assertThat(document.getPipelineVersion()).isNull();
        assertThat(document.getContentHash()).isNull();
        assertThat(document.getIndexedAt()).isNull();
    }
}
