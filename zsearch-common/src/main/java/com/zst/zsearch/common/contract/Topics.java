package com.zst.zsearch.common.contract;

public final class Topics {

    // 采集端 MediaCrawler 实际写入 search-topic，由适配层转换为流水线信封
    public static final String RAW_ARTICLE = "search-topic";
    public static final String RAW_ARTICLE_DLQ = "zsearch.raw.article.dlq";

    /** 监测方案快照（compacted，key=settingId）：Flink 据此维护打标规则广播态 */
    public static final String MONITOR_SETTING_SNAPSHOT = "monitor.setting.snapshot";

    private Topics() {
    }
}
