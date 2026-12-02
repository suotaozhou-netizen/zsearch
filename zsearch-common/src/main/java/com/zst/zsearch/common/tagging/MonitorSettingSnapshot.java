package com.zst.zsearch.common.tagging;

import lombok.Getter;
import lombok.Setter;

/**
 * Kafka compacted topic 中的监测方案快照：key=settingId，value 为本对象 JSON。
 * status=1 表示方案已删除，供 Flink 移除对应打标规则。
 */
@Getter
@Setter
public class MonitorSettingSnapshot {

    private Long id;
    private String name;
    private Integer queryMode;
    private Integer status;
    private String keywords;
    private String excludeKeywords;
    private Integer maxBackfillDays;
}
