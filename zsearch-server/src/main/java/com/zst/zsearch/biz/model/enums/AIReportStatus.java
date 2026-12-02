package com.zst.zsearch.biz.model.enums;

import lombok.Getter;

@Getter
public enum AIReportStatus {

    PENDING(0, "待提交"),
    RUNNING(1, "生成中"),
    SUCCESS(2, "成功"),
    FAILED(3, "失败"),
    DELETED(4, "已删除");

    private final int code;

    private final String description;

    AIReportStatus(int code, String description) {
        this.code = code;
        this.description = description;
    }

    public static String descriptionOf(Integer code) {
        for (AIReportStatus status : values()) {
            if (code != null && status.code == code) {
                return status.description;
            }
        }
        return "";
    }
}
