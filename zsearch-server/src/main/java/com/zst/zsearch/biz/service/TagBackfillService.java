package com.zst.zsearch.biz.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.json.JsonData;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zst.zsearch.biz.mapper.TagBackfillTaskMapper;
import com.zst.zsearch.biz.model.entity.MonitorSetting;
import com.zst.zsearch.biz.model.entity.TagBackfillTask;
import com.zst.zsearch.common.tagging.AhoCorasickMatcher;
import com.zst.zsearch.common.tagging.TaggingTerms;
import com.zst.zsearch.config.TaggingProperties;
import com.zst.zsearch.es.config.EsProperties;
import com.zst.zsearch.es.dto.Article;
import com.zst.zsearch.es.dto.ArticleExportBatch;
import com.zst.zsearch.es.dto.ArticleSearchRequest;
import com.zst.zsearch.es.service.ArticleSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 打标方案回溯：按 created_at 范围 search_after 扫描，Aho-Corasick 命中后用
 * bulk script 幂等追加 setting_tags。
 */
@Slf4j
@Service
public class TagBackfillService {

    private static final int STATUS_PENDING = 0;
    private static final int STATUS_RUNNING = 1;
    private static final int STATUS_SUCCESS = 2;
    private static final int STATUS_FAILED = 3;

    private static final int DEFAULT_BACKFILL_DAYS = 7;
    private static final int MAX_BACKFILL_DAYS = 7;

    private static final List<String> SCAN_FIELDS = List.of("id", "title", "text", "ocr", "asr");

    private static final String TAG_SCRIPT = """
            if (ctx._source.setting_tags == null) { ctx._source.setting_tags = []; }
            if (!ctx._source.setting_tags.contains(params.tag)) { ctx._source.setting_tags.add(params.tag); }
            """;

    private final TagBackfillTaskMapper taskMapper;
    private final ArticleSearchService articleSearchService;
    private final ElasticsearchClient esClient;
    private final EsProperties esProperties;
    private final TaggingProperties taggingProperties;

    public TagBackfillService(TagBackfillTaskMapper taskMapper,
                              ArticleSearchService articleSearchService,
                              ElasticsearchClient esClient,
                              EsProperties esProperties,
                              TaggingProperties taggingProperties) {
        this.taskMapper = taskMapper;
        this.articleSearchService = articleSearchService;
        this.esClient = esClient;
        this.esProperties = esProperties;
        this.taggingProperties = taggingProperties;
    }

    /**
     * 打标方案创建/更新后入队；已有待执行或执行中的任务时跳过。
     */
    public void enqueue(MonitorSetting setting) {
        if (setting == null || setting.getId() == null || !setting.isTagMode()
                || !Integer.valueOf(0).equals(setting.getStatus())
                || !taggingProperties.isEnabled()) {
            return;
        }
        Long active = taskMapper.selectCount(new LambdaQueryWrapper<TagBackfillTask>()
                .eq(TagBackfillTask::getSettingId, setting.getId())
                .in(TagBackfillTask::getStatus, STATUS_PENDING, STATUS_RUNNING));
        if (active != null && active > 0) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        TagBackfillTask task = new TagBackfillTask();
        task.setSettingId(setting.getId());
        task.setSettingName(setting.getName());
        task.setStatus(STATUS_PENDING);
        task.setBackfillDays(backfillDays(setting.getMaxBackfillDays()));
        task.setKeywords(setting.getKeywords());
        task.setExcludeKeywords(setting.getExcludeKeywords());
        task.setScannedCount(0);
        task.setTaggedCount(0);
        task.setCreateTime(now);
        task.setUpdateTime(now);
        taskMapper.insert(task);
        log.info("打标回溯任务已创建, taskId={}, settingId={}, days={}",
                task.getId(), setting.getId(), task.getBackfillDays());
    }

    /**
     * 方案删除时终止尚未开始的回溯；执行中的任务按关键词快照跑完，不影响查询。
     */
    public void cancelPending(Long settingId) {
        if (settingId == null) {
            return;
        }
        taskMapper.update(null, new LambdaUpdateWrapper<TagBackfillTask>()
                .set(TagBackfillTask::getStatus, STATUS_FAILED)
                .set(TagBackfillTask::getErrorMsg, "方案已删除")
                .set(TagBackfillTask::getUpdateTime, LocalDateTime.now())
                .eq(TagBackfillTask::getSettingId, settingId)
                .eq(TagBackfillTask::getStatus, STATUS_PENDING));
    }

    /**
     * 取一条待执行任务并同步执行（由调度器串行调用）。
     */
    public void runNext() {
        List<TagBackfillTask> tasks = taskMapper.selectList(new LambdaQueryWrapper<TagBackfillTask>()
                .eq(TagBackfillTask::getStatus, STATUS_PENDING)
                .orderByAsc(TagBackfillTask::getId)
                .last("LIMIT 1"));
        if (tasks.isEmpty()) {
            return;
        }
        TagBackfillTask task = tasks.get(0);
        int claimed = taskMapper.update(null, new LambdaUpdateWrapper<TagBackfillTask>()
                .set(TagBackfillTask::getStatus, STATUS_RUNNING)
                .set(TagBackfillTask::getUpdateTime, LocalDateTime.now())
                .eq(TagBackfillTask::getId, task.getId())
                .eq(TagBackfillTask::getStatus, STATUS_PENDING));
        if (claimed == 0) {
            return;
        }
        task.setStatus(STATUS_RUNNING);

        log.info("打标回溯开始, taskId={}, settingId={}, days={}",
                task.getId(), task.getSettingId(), task.getBackfillDays());
        try {
            execute(task);
            finish(task, STATUS_SUCCESS, null);
            log.info("打标回溯完成, taskId={}, scanned={}, tagged={}",
                    task.getId(), task.getScannedCount(), task.getTaggedCount());
        } catch (Exception e) {
            log.warn("打标回溯失败, taskId={}, error={}", task.getId(), e.getMessage());
            finish(task, STATUS_FAILED, e.getMessage());
        }
    }

    private void execute(TagBackfillTask task) throws IOException {
        List<String> terms = TaggingTerms.parse(task.getKeywords());
        if (terms.isEmpty()) {
            throw new IllegalStateException("回溯任务缺少关键词");
        }
        AhoCorasickMatcher include = AhoCorasickMatcher.build(terms);
        List<String> excludes = TaggingTerms.parse(task.getExcludeKeywords());
        AhoCorasickMatcher exclude = excludes.isEmpty() ? null : AhoCorasickMatcher.build(excludes);

        ArticleSearchRequest request = new ArticleSearchRequest();
        int days = backfillDays(task.getBackfillDays());
        request.setStartTime(LocalDateTime.now().minusDays(days)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));

        String tag = String.valueOf(task.getSettingId());
        int batchSize = Math.max(1, Math.min(taggingProperties.getBackfill().getBatchSize(), 2000));
        List<FieldValue> searchAfter = null;
        int scanned = 0;
        int tagged = 0;
        while (true) {
            ArticleExportBatch batch = articleSearchService.getArticleList(
                    request, searchAfter, batchSize, SCAN_FIELDS);
            List<Article> articles = batch.articles();
            if (articles.isEmpty()) {
                break;
            }

            List<String> matchedIds = new ArrayList<>();
            for (Article article : articles) {
                if (StringUtils.hasText(article.getId()) && matches(article, include, exclude)) {
                    matchedIds.add(article.getId());
                }
            }
            if (!matchedIds.isEmpty()) {
                bulkTag(matchedIds, tag);
                tagged += matchedIds.size();
            }
            scanned += articles.size();
            updateProgress(task, scanned, tagged);

            if (articles.size() < batchSize || batch.nextSearchAfter() == null) {
                break;
            }
            searchAfter = batch.nextSearchAfter();
        }
    }

    private void bulkTag(List<String> ids, String tag) throws IOException {
        BulkRequest.Builder builder = new BulkRequest.Builder();
        for (String id : ids) {
            builder.operations(op -> op.update(u -> u
                    .index(esProperties.getIndexName())
                    .id(id)
                    .retryOnConflict(3)
                    .action(a -> a.script(s -> s.inline(i -> i
                            .lang("painless")
                            .source(TAG_SCRIPT)
                            .params(Map.of("tag", JsonData.of(tag))))))));
        }
        BulkResponse response = esClient.bulk(builder.build());
        if (response.errors()) {
            long failures = response.items().stream()
                    .filter(item -> item.error() != null)
                    .count();
            log.warn("打标 bulk 部分失败, tag={}, docs={}, failures={}",
                    tag, ids.size(), failures);
        }
    }

    private static boolean matches(Article article, AhoCorasickMatcher include,
                                   AhoCorasickMatcher exclude) {
        StringBuilder builder = new StringBuilder();
        append(builder, article.getTitle());
        append(builder, article.getText());
        append(builder, article.getOcr());
        append(builder, article.getAsr());
        String text = builder.toString();
        if (!include.matches(text)) {
            return false;
        }
        return exclude == null || !exclude.matches(text);
    }

    private static void append(StringBuilder builder, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append(value);
    }

    private void updateProgress(TagBackfillTask task, int scanned, int tagged) {
        task.setScannedCount(scanned);
        task.setTaggedCount(tagged);
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.update(null, new LambdaUpdateWrapper<TagBackfillTask>()
                .set(TagBackfillTask::getScannedCount, scanned)
                .set(TagBackfillTask::getTaggedCount, tagged)
                .set(TagBackfillTask::getUpdateTime, task.getUpdateTime())
                .eq(TagBackfillTask::getId, task.getId()));
    }

    private void finish(TagBackfillTask task, int status, String error) {
        task.setStatus(status);
        task.setErrorMsg(truncate(error));
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.updateById(task);
    }

    private static int backfillDays(Integer days) {
        if (days == null || days < 1) {
            return DEFAULT_BACKFILL_DAYS;
        }
        return Math.min(days, MAX_BACKFILL_DAYS);
    }

    private static String truncate(String error) {
        if (!StringUtils.hasText(error)) {
            return null;
        }
        return error.length() > 1000 ? error.substring(0, 1000) : error;
    }
}
