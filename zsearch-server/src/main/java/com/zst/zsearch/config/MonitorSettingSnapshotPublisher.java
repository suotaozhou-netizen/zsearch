package com.zst.zsearch.config;

import com.zst.zsearch.biz.model.entity.MonitorSetting;
import com.zst.zsearch.common.json.JsonCodec;
import com.zst.zsearch.common.tagging.MonitorSettingSnapshot;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Properties;

/**
 * 将监测方案快照写入 compacted topic（key=settingId），供 Flink 广播态打标。
 * 发布失败只记录日志，不影响方案保存。
 */
@Slf4j
@Component
public class MonitorSettingSnapshotPublisher {

    private final TaggingProperties properties;

    private volatile KafkaProducer<String, String> producer;

    public MonitorSettingSnapshotPublisher(TaggingProperties properties) {
        this.properties = properties;
    }

    public void publish(MonitorSetting setting) {
        if (setting != null) {
            sendAll(List.of(setting));
        }
    }

    /**
     * 启动/批量发布只发送打标方案；单条发布保留原始模式，用于方案切换或删除时移除旧规则。
     */
    public void publishAll(Collection<MonitorSetting> settings) {
        if (settings == null || settings.isEmpty()) {
            return;
        }
        sendAll(settings.stream()
                .filter(setting -> Integer.valueOf(1).equals(setting.getQueryMode()))
                .toList());
    }

    private void sendAll(Collection<MonitorSetting> settings) {
        if (!properties.isEnabled() || settings == null || settings.isEmpty()) {
            return;
        }
        KafkaProducer<String, String> kafka = producer();
        if (kafka == null) {
            return;
        }
        for (MonitorSetting setting : settings) {
            if (setting.getId() == null) {
                continue;
            }
            try {
                kafka.send(new ProducerRecord<>(properties.getSnapshotTopic(),
                        String.valueOf(setting.getId()), JsonCodec.toJson(toSnapshot(setting))));
            } catch (RuntimeException e) {
                log.warn("监测方案快照发送失败, settingId={}, error={}", setting.getId(), e.getMessage());
            }
        }
        try {
            kafka.flush();
        } catch (RuntimeException e) {
            log.debug("监测方案快照 flush 失败: {}", e.getMessage());
        }
    }

    private synchronized KafkaProducer<String, String> producer() {
        if (producer != null) {
            return producer;
        }
        try {
            Properties props = new Properties();
            props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.getKafka().getBootstrapServers());
            props.put(ProducerConfig.CLIENT_ID_CONFIG, properties.getKafka().getClientId());
            props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            props.put(ProducerConfig.ACKS_CONFIG, "all");
            props.put(ProducerConfig.RETRIES_CONFIG, 3);
            props.put(ProducerConfig.LINGER_MS_CONFIG, 20);
            props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5000);
            props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5000);
            props.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 10000);
            producer = new KafkaProducer<>(props);
            return producer;
        } catch (RuntimeException e) {
            log.error("Kafka 生产者初始化失败, bootstrapServers={}, error={}",
                    properties.getKafka().getBootstrapServers(), e.getMessage());
            return null;
        }
    }

    private static MonitorSettingSnapshot toSnapshot(MonitorSetting setting) {
        MonitorSettingSnapshot snapshot = new MonitorSettingSnapshot();
        snapshot.setId(setting.getId());
        snapshot.setName(setting.getName());
        snapshot.setQueryMode(setting.getQueryMode());
        snapshot.setStatus(setting.getStatus());
        snapshot.setKeywords(setting.getKeywords());
        snapshot.setExcludeKeywords(setting.getExcludeKeywords());
        snapshot.setMaxBackfillDays(setting.getMaxBackfillDays());
        return snapshot;
    }

    @PreDestroy
    public void close() {
        KafkaProducer<String, String> kafka = producer;
        if (kafka != null) {
            kafka.close();
        }
    }
}
