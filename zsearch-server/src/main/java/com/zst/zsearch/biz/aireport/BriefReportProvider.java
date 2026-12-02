package com.zst.zsearch.biz.aireport;

import com.alibaba.fastjson2.JSON;
import com.zst.zsearch.biz.model.dto.AIReportCreateDto;
import com.zst.zsearch.biz.model.entity.AIReportTask;
import com.zst.zsearch.biz.model.enums.AIReportType;
import com.zst.zsearch.es.dto.Article;
import com.zst.zsearch.es.service.ArticleSearchService;
import com.zst.zsearch.util.AIAgentClient.AgentArticle;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 简报：单篇文章生成
 */
@Component
public class BriefReportProvider implements AIReportDataProvider {

    private final ArticleSearchService articleSearchService;

    public BriefReportProvider(ArticleSearchService articleSearchService) {
        this.articleSearchService = articleSearchService;
    }

    @Override
    public Set<Integer> supportTypes() {
        return Set.of(AIReportType.BRIEF.getCode());
    }

    @Override
    public ReportPayload build(AIReportTask task) {
        AIReportCreateDto snapshot = JSON.parseObject(task.getQuerySnapshot(), AIReportCreateDto.class);
        if (snapshot == null || !StringUtils.hasText(snapshot.getArticleId())) {
            throw new IllegalArgumentException("任务快照缺少 articleId");
        }
        Article article = articleSearchService.getById(snapshot.getArticleId());
        AgentArticle data = AgentArticleAssembler.from(article);
        String title = StringUtils.hasText(article.getTitle())
                ? article.getTitle()
                : AIReportType.BRIEF.getDescription();
        return new ReportPayload(AIReportType.BRIEF.getAgentReportType(), title, List.of(data));
    }
}
