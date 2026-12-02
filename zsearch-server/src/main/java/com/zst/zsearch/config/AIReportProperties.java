package com.zst.zsearch.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "zsearch.ai-report")
public class AIReportProperties {

    private Agent agent = new Agent();

    private Poll poll = new Poll();

    private Flash flash = new Flash();

    private Payload payload = new Payload();

    @Getter
    @Setter
    public static class Agent {

        private String baseUrl = "http://127.0.0.1:8889";

        private int connectTimeoutMs = 3_000;

        private int readTimeoutMs = 15_000;
    }

    @Getter
    @Setter
    public static class Poll {

        private long intervalMs = 3_000;

        private int batchSize = 20;

        private int maxDurationMinutes = 15;
    }

    @Getter
    @Setter
    public static class Flash {

        private int defaultTopN = 20;

        private int maxTopN = 100;
    }

    @Getter
    @Setter
    public static class Payload {

        /**
         * 单次提交给 agent 的数据体积上限（字符数），超限丢弃尾部文章
         */
        private int maxChars = 300_000;
    }
}
