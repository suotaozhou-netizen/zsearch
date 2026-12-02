package com.zst.zsearch.biz.aireport;

import com.alibaba.fastjson2.JSON;
import com.zst.zsearch.biz.model.dto.AIReportCreateDto;
import com.zst.zsearch.biz.model.dto.ArticleQueryConditionDto;
import com.zst.zsearch.biz.model.entity.AIReportTask;
import com.zst.zsearch.biz.model.enums.AIReportType;
import com.zst.zsearch.biz.search.export.ArticleExportConditionResolver;
import com.zst.zsearch.config.AIReportProperties;
import com.zst.zsearch.es.dto.Article;
import com.zst.zsearch.es.dto.ArticleSearchRequest;
import com.zst.zsearch.es.service.ArticleSearchService;
import com.zst.zsearch.util.AIAgentClient.AgentArticle;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 快报：按监测单元查询前 N 条舆情数据
 */
@Component
public class FlashReportProvider implements AIReportDataProvider {

    private static final List<String> SOURCE_FIELDS = List.of(
            "title", "text", "name", "url", "source", "siteId", "created_at",
            "ocr", "asr", "repost_count", "comment_count", "like_count",
            "collect_count", "follower_count");

    private final ArticleExportConditionResolver conditionResolver;
    private final ArticleSearchService articleSearchService;
    private final AIReportProperties properties;

    public FlashReportProvider(ArticleExportConditionResolver conditionResolver,
                               ArticleSearchService articleSearchService,
                               AIReportProperties properties) {
        this.conditionResolver = conditionResolver;
        this.articleSearchService = articleSearchService;
        this.properties = properties;
    }

    @Override
    public Set<Integer> supportTypes() {
        return Set.of(AIReportType.FLASH_GENERAL.getCode(),
                AIReportType.FLASH_KEYWORD.getCode(),
                AIReportType.FLASH_SOURCE.getCode());
    }

    @Override
    public ReportPayload build(AIReportTask task) {
        AIReportType type = AIReportType.fromCode(task.getReportType());
        AIReportCreateDto snapshot = JSON.parseObject(task.getQuerySnapshot(), AIReportCreateDto.class);
        if (snapshot == null) {
            throw new IllegalArgumentException("任务快照解析失败");
        }
        int topN = snapshot.getTopN() == null
                ? properties.getFlash().getDefaultTopN()
                : Math.min(snapshot.getTopN(), properties.getFlash().getMaxTopN());

        ArticleSearchRequest request = conditionResolver.resolve(toCondition(task, type, snapshot));
        request.setSortBy("created_at");
        request.setSortOrder("desc");
        List<Article> articles = articleSearchService.getArticleList(request, 0, topN, SOURCE_FIELDS);
        if (articles.isEmpty()) {
            throw new IllegalArgumentException("没有符合条件的舆情数据，无法生成快报");
        }

        List<AgentArticle> data = new ArrayList<>(articles.size());
        for (Article article : articles) {
            data.add(AgentArticleAssembler.from(article));
        }
        trimToMaxChars(data);
        return new ReportPayload(type.getAgentReportType(), type.getDescription(), data);
    }

    private ArticleQueryConditionDto toCondition(AIReportTask task, AIReportType type,
                                                 AIReportCreateDto snapshot) {
        ArticleQueryConditionDto condition = new ArticleQueryConditionDto();
        condition.setSettingId(task.getSettingId());
        condition.setMonitorType(type.getMonitorType().getCode());
        condition.setKeywords(snapshot.getKeywords());
        condition.setExcludeKeywords(snapshot.getExcludeKeywords());
        condition.setNearSlop(snapshot.getNearSlop());
        condition.setSearchScope(snapshot.getSearchScope());
        condition.setStartTime(snapshot.getStartTime());
        condition.setEndTime(snapshot.getEndTime());
        condition.setSources(snapshot.getSources());
        condition.setSiteIds(snapshot.getSiteIds());
        condition.setEmotions(snapshot.getEmotions());
        condition.setContentTypes(snapshot.getContentTypes());
        condition.setInformationTypes(snapshot.getInformationTypes());
        condition.setAddresses(snapshot.getAddresses());
        return condition;
    }

    private void trimToMaxChars(List<AgentArticle> data) {
        int maxChars = properties.getPayload().getMaxChars();
        while (data.size() > 1 && JSON.toJSONString(data).length() > maxChars) {
            data.remove(data.size() - 1);
        }
    }
}
