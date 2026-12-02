package com.zst.zsearch.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zst.zsearch.biz.mapper.MonitorSettingMapper;
import com.zst.zsearch.biz.model.entity.MonitorSetting;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 启动时只发布打标方案快照（queryMode=1）；包含已删除记录，用于清理 Flink 广播态。
 */
@Slf4j
@Component
public class MonitorSettingSnapshotInitializer {

    private final TaggingProperties properties;
    private final MonitorSettingMapper monitorSettingMapper;
    private final MonitorSettingSnapshotPublisher publisher;

    public MonitorSettingSnapshotInitializer(TaggingProperties properties,
                                             MonitorSettingMapper monitorSettingMapper,
                                             MonitorSettingSnapshotPublisher publisher) {
        this.properties = properties;
        this.monitorSettingMapper = monitorSettingMapper;
        this.publisher = publisher;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void publishAll() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            var settings = monitorSettingMapper.selectList(
                    new LambdaQueryWrapper<MonitorSetting>().eq(MonitorSetting::getQueryMode, 1));
            publisher.publishAll(settings);
            log.info("打标方案快照启动发布完成, count={}", settings.size());
        } catch (RuntimeException e) {
            log.warn("打标方案快照启动发布失败: {}", e.getMessage());
        }
    }
}
