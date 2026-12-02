package com.zst.zsearch.streaming.tagging;

import com.zst.zsearch.common.json.JsonCodec;
import com.zst.zsearch.common.tagging.MonitorSettingSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.apache.flink.streaming.api.functions.ProcessFunction;
import org.apache.flink.util.Collector;

@Slf4j
public class SnapshotParseFunction extends ProcessFunction<String, MonitorSettingSnapshot> {

    @Override
    public void processElement(String value, Context ctx, Collector<MonitorSettingSnapshot> out) {
        if (value == null || value.isBlank()) {
            return;
        }
        try {
            MonitorSettingSnapshot snapshot = JsonCodec.parse(value, MonitorSettingSnapshot.class);
            if (snapshot != null && snapshot.getId() != null) {
                out.collect(snapshot);
            }
        } catch (RuntimeException e) {
            log.warn("监测方案快照解析失败, value={}, error={}", value, e.getMessage());
        }
    }
}
