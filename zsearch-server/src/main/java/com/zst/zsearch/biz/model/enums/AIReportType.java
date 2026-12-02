package com.zst.zsearch.biz.model.enums;

import com.zst.zsearch.common.enums.MonitorType;
import lombok.Getter;

/**
 * AI 报告类型：编码中合并了报告种类与快报的监测类型
 */
@Getter
public enum AIReportType {

    BRIEF(1, "简报", "简报", null),
    FLASH_GENERAL(2, "快报-通用查询", "快报", MonitorType.GENERAL_QUERY),
    FLASH_KEYWORD(3, "快报-关键词监测", "快报", MonitorType.KEYWORD_MONITOR),
    FLASH_SOURCE(4, "快报-信源监测", "快报", MonitorType.SOURCE_MONITOR);

    private final int code;

    private final String description;

    /**
     * agent 侧 reportType 字面量：简报 / 快报
     */
    private final String agentReportType;

    /**
     * 快报对应的监测类型；简报为 null
     */
    private final MonitorType monitorType;

    AIReportType(int code, String description, String agentReportType, MonitorType monitorType) {
        this.code = code;
        this.description = description;
        this.agentReportType = agentReportType;
        this.monitorType = monitorType;
    }

    public boolean isFlash() {
        return monitorType != null;
    }

    public static AIReportType fromCode(Integer code) {
        if (code != null) {
            for (AIReportType type : values()) {
                if (type.code == code) {
                    return type;
                }
            }
        }
        throw new IllegalArgumentException("不支持的 AI 报告类型: " + code);
    }
}
