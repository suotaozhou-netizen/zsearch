package com.zst.zsearch.config;

import com.zst.zsearch.common.contract.Topics;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "zsearch.tagging")
public class TaggingProperties {

    /** 总开关：关闭后不发布方案快照，也不执行回溯任务 */
    private boolean enabled = true;

    private String snapshotTopic = Topics.MONITOR_SETTING_SNAPSHOT;

    private Kafka kafka = new Kafka();

    private Backfill backfill = new Backfill();

    @Getter
    @Setter
    public static class Kafka {

        private String bootstrapServers = "8.163.135.98:9092";

        private String clientId = "zsearch-server";
    }

    @Getter
    @Setter
    public static class Backfill {

        private int batchSize = 500;

        private long pollIntervalMs = 5000;
    }
}
