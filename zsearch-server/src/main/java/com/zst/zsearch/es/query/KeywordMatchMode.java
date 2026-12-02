package com.zst.zsearch.es.query;

import java.util.Locale;

public enum KeywordMatchMode {

    /**
     * 精确：多字关键词使用 ngram 短语匹配；单字、二字始终精确匹配。
     */
    PRECISE,

    /**
     * 宽松：多字关键词使用 ngram token 召回；单字、二字始终精确匹配。
     */
    LOOSE;

    private static final KeywordMatchMode DEFAULT_MODE = LOOSE;

    public static KeywordMatchMode from(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_MODE;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("不支持的匹配模式: " + value);
        }
    }
}
