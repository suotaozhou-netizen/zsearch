package com.zst.zsearch.schedule;

import com.zst.zsearch.biz.mapper.AIReportTaskMapper;
import com.zst.zsearch.biz.service.AIReportService;
import com.zst.zsearch.config.AIReportProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * AI 报告任务驱动：定时领取待提交任务并轮询 agent 状态
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "zsearch.ai-report.poll", name = "enabled", havingValue = "true")
public class AIReportScheduler {

    private final AIReportTaskMapper taskMapper;

    private final AIReportService aiReportService;

    private final AIReportProperties properties;

    private final Executor executor;

    /**
     * 单实例去重，避免上一轮请求未结束时重复提交/轮询同一任务
     */
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    public AIReportScheduler(AIReportTaskMapper taskMapper,
                             AIReportService aiReportService,
                             AIReportProperties properties,
                             @Qualifier("aiReportExecutor") Executor executor) {
        this.taskMapper = taskMapper;
        this.aiReportService = aiReportService;
        this.properties = properties;
        this.executor = executor;
    }

    @Scheduled(fixedDelayString = "${zsearch.ai-report.poll.interval-ms:3000}")
    public void tick() {
        try {
            aiReportService.failTimeoutTasks();
        } catch (Exception e) {
            log.error("AI报告超时检查失败", e);
        }
        int batchSize = properties.getPoll().getBatchSize();
        try {
            dispatch(taskMapper.selectPendingIds(batchSize), true);
            dispatch(taskMapper.selectRunningIds(batchSize), false);
        } catch (Exception e) {
            log.error("AI报告任务调度失败", e);
        }
    }

    private void dispatch(List<Long> ids, boolean submit) {
        for (Long id : ids) {
            if (!inFlight.add(id)) {
                continue;
            }
            executor.execute(() -> {
                try {
                    if (submit) {
                        aiReportService.submit(id);
                    } else {
                        aiReportService.poll(id);
                    }
                } catch (Exception e) {
                    log.error("AI报告{}任务异常: id={}", submit ? "提交" : "轮询", id, e);
                } finally {
                    inFlight.remove(id);
                }
            });
        }
    }
}
