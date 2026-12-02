package com.zst.zsearch.biz.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zst.zsearch.biz.mapper.SearchStopCharMapper;
import com.zst.zsearch.biz.model.entity.SearchStopChar;
import com.zst.zsearch.common.search.KeywordSingleCharPolicy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
public class StopCharCache {

    private static final int STATUS_ENABLED = 0;

    private final SearchStopCharMapper searchStopCharMapper;

    public StopCharCache(SearchStopCharMapper searchStopCharMapper) {
        this.searchStopCharMapper = searchStopCharMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadOnStartup() {
        reload();
    }

    @Scheduled(fixedDelayString = "${zsearch.keyword.stop-char.reload-ms:60000}")
    public void reload() {
        try {
            List<SearchStopChar> rows = searchStopCharMapper.selectList(
                    new LambdaQueryWrapper<SearchStopChar>()
                            .eq(SearchStopChar::getStatus, STATUS_ENABLED));
            if (rows.isEmpty()) {
                log.warn("无意义单字表为空，继续使用内置默认停用字");
                KeywordSingleCharPolicy.resetToDefault();
                return;
            }
            KeywordSingleCharPolicy.updateStopChars(rows.stream()
                    .map(SearchStopChar::getCharValue)
                    .toList());
            log.info("无意义单字缓存加载完成, count={}", rows.size());
        } catch (RuntimeException e) {
            log.warn("无意义单字缓存加载失败，继续使用当前停用字: {}", e.getMessage());
        }
    }
}
