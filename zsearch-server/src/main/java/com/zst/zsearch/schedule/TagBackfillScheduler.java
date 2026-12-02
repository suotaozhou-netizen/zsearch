package com.zst.zsearch.schedule;

import com.zst.zsearch.biz.service.TagBackfillService;
import com.zst.zsearch.config.TaggingProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 串行执行回溯任务：同一时刻最多一个回溯在跑，避免批量刷 ES。
 */
@Slf4j
@Component
public class TagBackfillScheduler {

    private final TagBackfillService tagBackfillService;
    private final TaggingProperties taggingProperties;
    private final Executor executor;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public TagBackfillScheduler(TagBackfillService tagBackfillService,
                                TaggingProperties taggingProperties,
                                @Qualifier("tagBackfillExecutor") Executor executor) {
        this.tagBackfillService = tagBackfillService;
        this.taggingProperties = taggingProperties;
        this.executor = executor;
    }

    @Scheduled(fixedDelayString = "${zsearch.tagging.backfill.poll-interval-ms:5000}")
    public void tick() {
        if (!taggingProperties.isEnabled() || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    tagBackfillService.runNext();
                } catch (RuntimeException e) {
                    log.warn("打标回溯执行异常: {}", e.getMessage());
                } finally {
                    running.set(false);
                }
            });
        } catch (RuntimeException e) {
            running.set(false);
            log.warn("打标回溯提交失败: {}", e.getMessage());
        }
    }
}
