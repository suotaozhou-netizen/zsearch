package com.zst.zsearch.util;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.zst.zsearch.config.AIReportProperties;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * zsearch-agent 内部接口客户端：提交报告、查询任务、取消任务。
 * agent 侧只负责任务编排与 LLM 调用，取数与结果持久化由后端完成。
 */
@Slf4j
@Component
public class AIAgentClient {

    private final RestClient client;

    public AIAgentClient(AIReportProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getAgent().getConnectTimeoutMs());
        factory.setReadTimeout(properties.getAgent().getReadTimeoutMs());
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(properties.getAgent().getBaseUrl())
                .requestFactory(factory);
        this.client = builder.build();
        log.info("AI agent 客户端初始化: baseUrl={}", properties.getAgent().getBaseUrl());
    }

    /**
     * 提交报告任务：jobId 为幂等键，建议直接使用后端任务 id
     */
    public AgentTaskView submit(String jobId, String reportType, List<AgentArticle> data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jobId", jobId);
        body.put("reportType", reportType);
        body.put("data", data);
        return exchange("提交", () -> client.post()
                .uri("/v1/reports")
                .contentType(MediaType.APPLICATION_JSON)
                .body(JSON.toJSONString(body))
                .retrieve()
                .body(String.class));
    }

    public AgentTaskView get(String taskId) {
        return exchange("查询", () -> client.get()
                .uri("/v1/reports/{taskId}", taskId)
                .retrieve()
                .body(String.class));
    }

    public AgentTaskView cancel(String taskId) {
        return exchange("取消", () -> client.post()
                .uri("/v1/reports/{taskId}/cancel")
                .retrieve()
                .body(String.class));
    }

    private AgentTaskView exchange(String action, Supplier<String> call) {
        try {
            String body = call.get();
            log.debug("AI agent {}响应: {}", action, body);
            return parse(body);
        } catch (RestClientResponseException e) {
            throw new AIAgentException(e.getStatusCode().value(),
                    "agent " + action + "失败: " + e.getResponseBodyAsString(),
                    e.getStatusCode().is5xxServerError(), e);
        } catch (ResourceAccessException e) {
            throw new AIAgentException(-1, "agent " + action + "连接失败: " + e.getMessage(), true, e);
        }
    }

    private AgentTaskView parse(String body) {
        JSONObject obj = body == null ? null : JSON.parseObject(body);
        if (obj == null) {
            throw new AIAgentException(-1, "agent 返回空响应", true, null);
        }
        AgentTaskView view = new AgentTaskView();
        view.setTaskId(obj.getString("taskId"));
        view.setReportType(obj.getString("reportType"));
        view.setStatus(obj.getString("status"));
        view.setError(obj.getString("error"));
        JSONObject document = obj.getJSONObject("document");
        view.setDocumentJson(document == null ? null : document.toJSONString());
        return view;
    }

    @Getter
    @Setter
    public static class AgentArticle {

        private String title;

        private String text;

        private String name;

        private String url;

        private String source;

        private String siteId;

        private String createdAt;

        private String ocr;

        private String asr;

        private Long repostCount;

        private Long commentCount;

        private Long likeCount;

        private Long collectCount;

        private Long followerCount;
    }

    @Getter
    @Setter
    public static class AgentTaskView {

        private String taskId;

        private String reportType;

        private String status;

        private String error;

        /**
         * ReportDocument 原始 JSON，成功时由后端直接落库
         */
        private String documentJson;
    }

    public static class AIAgentException extends RuntimeException {

        private final int statusCode;

        private final boolean retryable;

        public AIAgentException(int statusCode, String message, boolean retryable, Throwable cause) {
            super(message, cause);
            this.statusCode = statusCode;
            this.retryable = retryable;
        }

        public int getStatusCode() {
            return statusCode;
        }

        public boolean isRetryable() {
            return retryable;
        }
    }
}
