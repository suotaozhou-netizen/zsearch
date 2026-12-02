package com.zst.zsearch.common.enrich;

import com.zst.zsearch.common.enums.ContentType;
import com.zst.zsearch.common.enums.InformationType;
import com.zst.zsearch.common.model.ArticleIndexDocument;
import com.zst.zsearch.common.model.RawArticle;
import com.zst.zsearch.common.text.TextNormalizer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 补全内容类型/信息类型，并归一化涉及地数组。
 */
public class ClassificationEnricher implements ArticleEnricher {

    private static final int MAX_ADDRESS_COUNT = 20;
    private static final int MAX_ADDRESS_LENGTH = 128;

    @Override
    public void enrich(RawArticle source, ArticleIndexDocument target) {
        if (target.getContentType() == null) {
            target.setContentType(deriveContentType(target));
        }
        if (target.getInformationType() == null) {
            target.setInformationType(InformationType.ORIGINAL.getCode());
        }
        target.setAddress(normalizeAddress(source.getAddress()));
    }

    private int deriveContentType(ArticleIndexDocument document) {
        if (document.getVideoList() != null && !document.getVideoList().isEmpty()) {
            return ContentType.VIDEO.getCode();
        }
        if (document.getImageList() != null && !document.getImageList().isEmpty()) {
            return ContentType.IMAGE_TEXT.getCode();
        }
        return ContentType.TEXT.getCode();
    }

    private List<String> normalizeAddress(List<String> address) {
        if (address == null || address.isEmpty()) {
            return List.of();
        }
        Set<String> values = new LinkedHashSet<>();
        for (String item : address) {
            if (item == null) {
                continue;
            }
            String value = TextNormalizer.toSimplified(item.trim());
            if (value.isEmpty()) {
                continue;
            }
            if (value.length() > MAX_ADDRESS_LENGTH) {
                value = value.substring(0, MAX_ADDRESS_LENGTH);
            }
            values.add(value);
            if (values.size() >= MAX_ADDRESS_COUNT) {
                break;
            }
        }
        return new ArrayList<>(values);
    }
}
