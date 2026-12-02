package com.zst.zsearch.es.query;

import lombok.Getter;

import java.util.List;
import java.util.Locale;

@Getter
public enum EsSearchScope {

    FULL_TEXT(
            List.of("all_content"),
            List.of("all_content.single"),
            "all_content",
            "all_content.single"
    ),
    TITLE(
            List.of("title.ngram^2.0"),
            List.of("title.single"),
            "title.ngram",
            "title.single"
    ),
    TEXT(
            List.of("text.ngram^2.0"),
            List.of("text.single"),
            "text.ngram",
            "text.single"
    ),
    OCR(
            List.of("ocr.ngram^2.0"),
            List.of("ocr.single"),
            "ocr.ngram",
            "ocr.single"
    ),
    ASR(
            List.of("asr.ngram^2.0"),
            List.of("asr.single"),
            "asr.ngram",
            "asr.single"
    ),
    NAME(
            List.of("name"),
            List.of("name.single"),
            "name",
            "name.single"
    ),
    SOURCE(
            List.of(),
            List.of(),
            null,
            null
    );

    private final List<String> recallFields;
    private final List<String> singleFields;
    private final String nearField;
    private final String nearSingleField;

    EsSearchScope(List<String> recallFields, List<String> singleFields,
                  String nearField, String nearSingleField) {
        this.recallFields = recallFields;
        this.singleFields = singleFields;
        this.nearField = nearField;
        this.nearSingleField = nearSingleField;
    }

    public static EsSearchScope from(String value) {
        if (value == null || value.isBlank()) {
            return FULL_TEXT;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("不支持的搜索方式: " + value);
        }
    }
}
