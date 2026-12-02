package com.zst.zsearch.biz.aireport;

import com.zst.zsearch.biz.model.entity.AIReportTask;
import com.zst.zsearch.util.AIAgentClient.AgentArticle;

import java.util.List;
import java.util.Set;

/**
 * 报告取数策略：按 reportType 路由，不同报告各自组装 agent 载荷
 */
public interface AIReportDataProvider {

    Set<Integer> supportTypes();

    ReportPayload build(AIReportTask task);

    record ReportPayload(String agentReportType, String title, List<AgentArticle> data) {
    }
}
