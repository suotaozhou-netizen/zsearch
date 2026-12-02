package com.zst.zsearch.common.enrich;

import com.zst.zsearch.common.model.ArticleIndexDocument;
import com.zst.zsearch.common.model.RawArticle;

public class TextLengthEnricher implements ArticleEnricher {

    @Override
    public void enrich(RawArticle source, ArticleIndexDocument target) {
        String text = target.getText();
        target.setTextLength(TextSupport.hasText(text) ? text.length() : 0);
    }
}
