package com.zst.zsearch.common.enums;

import lombok.Getter;

@Getter
public enum ContentType {

    TEXT(1, "文本"),
    IMAGE_TEXT(2, "图文"),
    VIDEO(3, "视频");

    private final int code;
    private final String label;

    ContentType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static ContentType fromCode(int code) {
        ContentType type = fromCodeOrNull(code);
        if (type == null) {
            throw new IllegalArgumentException("不支持的内容类型: " + code);
        }
        return type;
    }

    public static ContentType fromCodeOrNull(int code) {
        for (ContentType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        return null;
    }
}
