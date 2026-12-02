package com.zst.zsearch.biz.aireport;

import com.zst.zsearch.es.dto.Article;
import com.zst.zsearch.util.AIAgentClient.AgentArticle;

/**
 * ES 文档 → agent 入参，单字段截断控制提交体积
 */
final class AgentArticleAssembler {

    private static final int TITLE_MAX = 500;

    private static final int TEXT_MAX = 20_000;

    private AgentArticleAssembler() {
    }

    static AgentArticle from(Article article) {
        AgentArticle target = new AgentArticle();
        target.setTitle(cut(article.getTitle(), TITLE_MAX));
        target.setText(cut(article.getText(), TEXT_MAX));
        target.setName(cut(article.getName(), TITLE_MAX));
        target.setUrl(article.getUrl());
        target.setSource(article.getSource());
        target.setSiteId(article.getSiteId());
        target.setCreatedAt(article.getCreatedAt());
        target.setOcr(cut(article.getOcr(), TEXT_MAX));
        target.setAsr(cut(article.getAsr(), TEXT_MAX));
        target.setRepostCount(article.getRepostCount());
        target.setCommentCount(article.getCommentCount());
        target.setLikeCount(article.getLikeCount());
        target.setCollectCount(article.getCollectCount());
        target.setFollowerCount(article.getFollowerCount());
        return target;
    }

    private static String cut(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
