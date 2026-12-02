package com.zst.zsearch.streaming.config;

import com.zst.zsearch.common.contract.Topics;
import com.zst.zsearch.streaming.dlq.DlqConfig;
import com.zst.zsearch.streaming.sink.EsSinkConfig;
import lombok.Getter;
import org.apache.flink.api.java.utils.ParameterTool;

import java.util.Map;

@Getter
public final class JobOptions {

    private final String kafkaBootstrapServers;
    private final String topic;
    private final String groupId;
    private final String dlqTopic;

    private final boolean taggingEnabled;
    private final String snapshotTopic;
    private final String snapshotGroupId;

    private final String esUris;
    private final String esUsername;
    private final String esPassword;
    private final String esIndex;

    private final int pipelineVersion;
    private final int dedupTtlDays;

    private final int batchSize;
    private final long flushIntervalMs;
    private final int maxBufferBytes;
    private final int maxRetries;
    private final long backoffBaseMs;

    private final int parallelism;
    private final String checkpointDir;
    private final Long fromTimestamp;
    private final Long toTimestamp;

    private JobOptions(ParameterTool params, Map<String, String> env) {
        this.kafkaBootstrapServers = resolve(params, env,
                "kafka.bootstrap.servers", "ZSEARCH_KAFKA_SERVERS", "localhost:9092");
        this.topic = params.get("kafka.topic", Topics.RAW_ARTICLE);
        this.groupId = params.get("kafka.group.id", "zsearch-ingest-v1");
        this.dlqTopic = params.get("kafka.dlq.topic", Topics.RAW_ARTICLE_DLQ);

        this.taggingEnabled = params.getBoolean("tagging.enabled", true);
        this.snapshotTopic = params.get("tagging.topic", Topics.MONITOR_SETTING_SNAPSHOT);
        this.snapshotGroupId = params.get("tagging.group.id", "zsearch-ingest-tagging");

        this.esUris = resolve(params, env, "es.uris", "ZSEARCH_ES_URIS", "http://localhost:9200");
        this.esUsername = resolve(params, env, "es.username", "ZSEARCH_ES_USERNAME", "");
        this.esPassword = resolve(params, env, "es.password", "ZSEARCH_ES_PASSWORD", "");
        this.esIndex = params.get("es.index", "zsearch_article");

        this.pipelineVersion = params.getInt("pipeline.version", 1);
        this.dedupTtlDays = params.getInt("dedup.ttl.days", 30);

        this.batchSize = params.getInt("sink.batch.size", 500);
        this.flushIntervalMs = params.getLong("sink.flush.interval.ms", 1000);
        this.maxBufferBytes = params.getInt("sink.max.buffer.bytes", 5 * 1024 * 1024);
        this.maxRetries = params.getInt("sink.max.retries", 5);
        this.backoffBaseMs = params.getLong("sink.backoff.base.ms", 200);

        this.parallelism = params.getInt("parallelism", 1);
        this.checkpointDir = params.get("checkpoint.dir", null);
        this.fromTimestamp = params.has("from.timestamp") ? params.getLong("from.timestamp") : null;
        this.toTimestamp = params.has("to.timestamp") ? params.getLong("to.timestamp") : null;

        if (fromTimestamp != null && toTimestamp != null && fromTimestamp > toTimestamp) {
            throw new IllegalArgumentException("from.timestamp 不能大于 to.timestamp");
        }
    }

    public static JobOptions fromArgs(String[] args) {
        return fromArgs(args, System.getenv());
    }

    /**
     * 优先级：命令行 > 环境变量 > 默认值。凭证只走环境变量，避免出现在进程参数与 job graph 中。
     */
    public static JobOptions fromArgs(String[] args, Map<String, String> env) {
        return new JobOptions(ParameterTool.fromArgs(args), env == null ? Map.of() : env);
    }

    private static String resolve(ParameterTool params, Map<String, String> env,
                                  String key, String envKey, String defaultValue) {
        String cliValue = params.get(key);
        if (cliValue != null) {
            return cliValue;
        }
        String envValue = env.get(envKey);
        if (envValue != null && !envValue.isBlank()) {
            return envValue.trim();
        }
        return defaultValue;
    }

    public EsSinkConfig toEsSinkConfig() {
        EsSinkConfig config = new EsSinkConfig();
        config.setUris(esUris);
        config.setUsername(esUsername);
        config.setPassword(esPassword);
        config.setIndex(esIndex);
        config.setBatchSize(batchSize);
        config.setFlushIntervalMs(flushIntervalMs);
        config.setMaxBufferBytes(maxBufferBytes);
        config.setMaxRetries(maxRetries);
        config.setBackoffBaseMs(backoffBaseMs);
        config.setDlqBootstrapServers(kafkaBootstrapServers);
        config.setDlqTopic(dlqTopic);
        return config;
    }

    public DlqConfig toDlqConfig() {
        DlqConfig config = new DlqConfig();
        config.setBootstrapServers(kafkaBootstrapServers);
        config.setTopic(dlqTopic);
        return config;
    }
}
