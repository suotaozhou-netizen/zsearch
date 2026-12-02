package com.zst.zsearch.streaming.config;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobOptionsTest {

    @Test
    void appliesDefaults() {
        JobOptions options = JobOptions.fromArgs(new String[0], Map.of());

        assertThat(options.getKafkaBootstrapServers()).isEqualTo("localhost:9092");
        assertThat(options.getEsUris()).isEqualTo("http://localhost:9200");
        assertThat(options.getTopic()).isEqualTo("search-topic");
        assertThat(options.getGroupId()).isEqualTo("zsearch-ingest-v1");
        assertThat(options.getDlqTopic()).isEqualTo("zsearch.raw.article.dlq");
        assertThat(options.getEsIndex()).isEqualTo("zsearch_article");
        assertThat(options.getPipelineVersion()).isEqualTo(1);
        assertThat(options.getDedupTtlDays()).isEqualTo(30);
        assertThat(options.getFromTimestamp()).isNull();
        assertThat(options.getToTimestamp()).isNull();
    }

    @Test
    void parsesOverrides() {
        JobOptions options = JobOptions.fromArgs(new String[]{
                "--kafka.group.id", "zsearch-replay-20261121",
                "--es.index", "zsearch_article_rebuild_20261121",
                "--pipeline.version", "2",
                "--from.timestamp", "1000",
                "--to.timestamp", "2000",
                "--checkpoint.dir", "file:///data/flink/checkpoints"
        });

        assertThat(options.getGroupId()).isEqualTo("zsearch-replay-20261121");
        assertThat(options.getEsIndex()).isEqualTo("zsearch_article_rebuild_20261121");
        assertThat(options.getPipelineVersion()).isEqualTo(2);
        assertThat(options.getFromTimestamp()).isEqualTo(1000L);
        assertThat(options.getToTimestamp()).isEqualTo(2000L);
        assertThat(options.getCheckpointDir()).isEqualTo("file:///data/flink/checkpoints");
    }

    @Test
    void readsConnectionAndCredentialsFromEnv() {
        JobOptions options = JobOptions.fromArgs(new String[0], Map.of(
                "ZSEARCH_KAFKA_SERVERS", "kafka:9092",
                "ZSEARCH_ES_URIS", "https://es:9200",
                "ZSEARCH_ES_USERNAME", "reader",
                "ZSEARCH_ES_PASSWORD", "secret"));

        assertThat(options.getKafkaBootstrapServers()).isEqualTo("kafka:9092");
        assertThat(options.getEsUris()).isEqualTo("https://es:9200");
        assertThat(options.getEsUsername()).isEqualTo("reader");
        assertThat(options.getEsPassword()).isEqualTo("secret");
    }

    @Test
    void cliOverridesEnv() {
        JobOptions options = JobOptions.fromArgs(
                new String[]{"--kafka.bootstrap.servers", "cli:9092", "--es.index", "rebuild"},
                Map.of("ZSEARCH_KAFKA_SERVERS", "env:9092"));

        assertThat(options.getKafkaBootstrapServers()).isEqualTo("cli:9092");
        assertThat(options.getEsIndex()).isEqualTo("rebuild");
    }

    @Test
    void blankEnvFallsBackToDefault() {
        JobOptions options = JobOptions.fromArgs(new String[0],
                Map.of("ZSEARCH_ES_URIS", "  "));

        assertThat(options.getEsUris()).isEqualTo("http://localhost:9200");
    }

    @Test
    void rejectsInvertedReplayWindow() {
        assertThatThrownBy(() -> JobOptions.fromArgs(new String[]{
                "--from.timestamp", "2000",
                "--to.timestamp", "1000"
        })).isInstanceOf(IllegalArgumentException.class);
    }
}
