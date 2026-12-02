package com.zst.zsearch.common.enrich;

import com.zst.zsearch.common.model.ArticleIndexDocument;
import com.zst.zsearch.common.model.RawArticle;
import com.zst.zsearch.common.text.TextNormalizer;

import java.util.List;

/**
 * 固定顺序的富化链：先复制原始字段，再依次执行纯规则。
 * 顺序是契约的一部分，调整顺序会改变产出结果。
 */
public final class EnricherChain {

    private final List<ArticleEnricher> enrichers;

    public EnricherChain() {
        this(defaults());
    }

    public EnricherChain(List<ArticleEnricher> enrichers) {
        this.enrichers = List.copyOf(enrichers);
    }

    public static List<ArticleEnricher> defaults() {
        return List.of(
                new TextLengthEnricher(),
                new InteractionCountEnricher(),
                new ClassificationEnricher(),
                new AddressEnricher(),
                new EmotionEnricher());
    }

    public ArticleIndexDocument assemble(String articleId, RawArticle raw) {
        ArticleIndexDocument document = new ArticleIndexDocument();
        document.setId(articleId);
        document.setTitle(TextNormalizer.toSimplified(raw.getTitle()));
        document.setText(TextNormalizer.toSimplified(raw.getText()));
        document.setName(TextNormalizer.toSimplified(raw.getName()));
        document.setSource(raw.getSource());
        document.setUrl(raw.getUrl());
        document.setHomeUrl(raw.getHomeUrl());
        document.setAvatar(raw.getAvatar());
        document.setCreatedAt(raw.getCreatedAt());
        document.setCrawlerTime(raw.getCrawlerTime());
        document.setEmotion(raw.getEmotion());
        document.setContentType(raw.getContentType());
        document.setInformationType(raw.getInformationType());
        document.setAddress(raw.getAddress());
        document.setOcr(TextNormalizer.toSimplified(raw.getOcr()));
        document.setAsr(TextNormalizer.toSimplified(raw.getAsr()));
        document.setRepostCount(raw.getRepostCount());
        document.setCommentCount(raw.getCommentCount());
        document.setLikeCount(raw.getLikeCount());
        document.setFollowerCount(raw.getFollowerCount());
        document.setCollectCount(raw.getCollectCount());
        document.setSiteId(raw.getSiteId());
        document.setUserId(raw.getUserId());
        document.setImageList(raw.getImageList());
        document.setVideoList(raw.getVideoList());
        document.setRawVersion(raw.getRawVersion());

        for (ArticleEnricher enricher : enrichers) {
            enricher.enrich(raw, document);
        }
        return document;
    }
}
