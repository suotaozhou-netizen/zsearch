package com.zst.zsearch.common.enums;

import lombok.Getter;

@Getter
public enum InformationType {

    ORIGINAL(1, "原创"),
    REPOST(2, "转发"),
    COMMENT(3, "评论");

    private final int code;
    private final String label;

    InformationType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public static InformationType fromCode(int code) {
        InformationType type = fromCodeOrNull(code);
        if (type == null) {
            throw new IllegalArgumentException("不支持的信息类型: " + code);
        }
        return type;
    }

    public static InformationType fromCodeOrNull(int code) {
        for (InformationType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        return null;
    }
}
