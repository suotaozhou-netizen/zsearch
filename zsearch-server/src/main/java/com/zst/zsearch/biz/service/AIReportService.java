package com.zst.zsearch.biz.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zst.zsearch.auth.security.AuthUtils;
import com.zst.zsearch.auth.security.LoginUser;
import com.zst.zsearch.biz.aireport.AIReportDataProvider;
import com.zst.zsearch.biz.aireport.AIReportDataProvider.ReportPayload;
import com.zst.zsearch.biz.mapper.AIReportTaskMapper;
import com.zst.zsearch.biz.model.dto.AIReportCreateDto;
import com.zst.zsearch.biz.model.dto.AIReportQueryDto;
import com.zst.zsearch.biz.model.entity.AIReportTask;
import com.zst.zsearch.biz.model.enums.AIReportStatus;
import com.zst.zsearch.biz.model.enums.AIReportType;
import com.zst.zsearch.biz.model.vo.AIReportTaskVo;
import com.zst.zsearch.common.PageVo;
import com.zst.zsearch.config.AIReportProperties;
import com.zst.zsearch.util.AIAgentClient;
import com.zst.zsearch.util.AIAgentClient.AIAgentException;
import com.zst.zsearch.util.AIAgentClient.AgentTaskView;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
public class AIReportService {

    private static final int ERROR_MSG_MAX_LENGTH = 1_000;

    private final AIReportTaskMapper taskMapper;

    private final Map<Integer, AIReportDataProvider> providers;

    private final AIAgentClient agentClient;

    private final AIReportProperties properties;

    public AIReportService(AIReportTaskMapper taskMapper,
                           List<AIReportDataProvider> providerList,
                           AIAgentClient agentClient,
                           AIReportProperties properties) {
        this.taskMapper = taskMapper;
        this.agentClient = agentClient;
        this.properties = properties;
        Map<Integer, AIReportDataProvider> map = new HashMap<>();
        for (AIReportDataProvider provider : providerList) {
            for (Integer type : provider.supportTypes()) {
                map.put(type, provider);
            }
        }
        this.providers = Collections.unmodifiableMap(map);
    }

    /**
     * 简报：由单篇文章 id 生成
     */
    public AIReportTaskVo createSimpleReport(String id) {
        if (!StringUtils.hasText(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id 不能为空");
        }
        AIReportCreateDto dto = new AIReportCreateDto();
        dto.setReportType(AIReportType.BRIEF.getCode());
        dto.setArticleId(id.trim());
        return doCreate(AIReportType.BRIEF, dto);
    }

    private AIReportTaskVo doCreate(AIReportType type, AIReportCreateDto dto) {
        LoginUser user = AuthUtils.currentUser();
        LocalDateTime now = LocalDateTime.now();

        AIReportTask task = new AIReportTask();
        task.setReportType(type.getCode());
        task.setSettingId(dto.getSettingId());
        task.setQuerySnapshot(JSON.toJSONString(dto));
        task.setStatus(AIReportStatus.PENDING.getCode());
        task.setCreateUserId(user.id());
        task.setCreateUserName(user.username());
        task.setCreateTime(now);
        task.setUpdateTime(now);
        taskMapper.insert(task);
        log.info("AI报告任务创建: id={}, reportType={}", task.getId(), type.getDescription());
        return toVo(task);
    }

    public PageVo<AIReportTaskVo> list(AIReportQueryDto query) {
        int pageNo = query.getPageNo() == null ? 1 : query.getPageNo();
        int pageSize = query.getPageSize() == null ? 10 : query.getPageSize();

        LambdaQueryWrapper<AIReportTask> wrapper = new LambdaQueryWrapper<>();
        if (query.getReportType() != null) {
            wrapper.eq(AIReportTask::getReportType, query.getReportType());
        }
        wrapper.ne(AIReportTask::getStatus, AIReportStatus.DELETED.getCode());
        if (StringUtils.hasText(query.getKeywords())) {
            wrapper.like(AIReportTask::getTitle, query.getKeywords().trim());
        }
        wrapper.orderByDesc(AIReportTask::getId);

        Page<AIReportTask> result = taskMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<AIReportTaskVo> records = result.getRecords().stream()
                .map(this::toVo)
                .toList();
        return PageVo.of(pageNo, pageSize, result.getTotal(), records);
    }

    public AIReportTaskVo detail(Long id) {
        AIReportTask task = requireTask(id);
        AIReportTaskVo vo = toVo(task);
        vo.setDocument(task.getDocument());
        return vo;
    }

    /**
     * 下载成功生成的报告：优先 plain_text，缺失时按 sections 拼接 Markdown
     */
    public ReportDownload download(Long id) {
        AIReportTask task = requireTask(id);
        if (!Integer.valueOf(AIReportStatus.SUCCESS.getCode()).equals(task.getStatus())
                || !StringUtils.hasText(task.getDocument())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "报告尚未生成完成");
        }
        String baseName = StringUtils.hasText(task.getTitle()) ? task.getTitle() : "AI报告-" + id;
        baseName = baseName.replaceAll("[\\\\/:*?\"<>|\\r\\n]+", "_").trim();
        if (baseName.isEmpty()) {
            baseName = "AI报告-" + id;
        }
        return new ReportDownload(baseName + ".md", reportMarkdown(task.getDocument()));
    }

    private String reportMarkdown(String documentJson) {
        JSONObject document;
        try {
            document = JSON.parseObject(documentJson);
        } catch (Exception e) {
            return documentJson;
        }
        if (document == null) {
            return documentJson;
        }
        String plainText = document.getString("plain_text");
        if (!StringUtils.hasText(plainText)) {
            // agent 侧契约序列化为 camelCase
            plainText = document.getString("plainText");
        }
        if (StringUtils.hasText(plainText)) {
            return plainText;
        }
        StringBuilder builder = new StringBuilder();
        String title = document.getString("title");
        if (StringUtils.hasText(title)) {
            builder.append("# ").append(title).append("\n\n");
        }
        JSONArray sections = document.getJSONArray("sections");
        if (sections != null) {
            for (int i = 0; i < sections.size(); i++) {
                JSONObject section = sections.getJSONObject(i);
                if (section == null) {
                    continue;
                }
                String heading = section.getString("heading");
                String markdown = section.getString("markdown");
                if (StringUtils.hasText(heading)) {
                    builder.append("## ").append(heading).append("\n\n");
                }
                if (StringUtils.hasText(markdown)) {
                    builder.append(markdown).append("\n\n");
                }
            }
        }
        return builder.length() > 0 ? builder.toString() : documentJson;
    }

    public record ReportDownload(String filename, String content) {
    }

    public void delete(Long id) {
        AIReportTask task = requireTask(id);
        if (task.getStatus() == AIReportStatus.PENDING.getCode()
                || task.getStatus() == AIReportStatus.RUNNING.getCode()) {
            cancelQuietly(id);
        }
        taskMapper.update(null, new UpdateWrapper<AIReportTask>()
                .eq("id", id)
                .ne("status", AIReportStatus.DELETED.getCode())
                .set("status", AIReportStatus.DELETED.getCode())
                .set("update_time", LocalDateTime.now()));
        log.info("AI报告任务已删除: id={}", id);
    }

    /**
     * 提交待执行任务：取数后调用 agent，jobId 使用任务 id 保证幂等
     */
    public void submit(Long id) {
        AIReportTask task = taskMapper.selectById(id);
        if (task == null || task.getStatus() != AIReportStatus.PENDING.getCode()) {
            return;
        }
        AIReportDataProvider provider = providers.get(task.getReportType());
        if (provider == null) {
            markFailed(id, "不支持的报告类型: " + task.getReportType());
            return;
        }

        ReportPayload payload;
        try {
            payload = provider.build(task);
        } catch (IllegalArgumentException | ResponseStatusException e) {
            markFailed(id, e.getMessage());
            return;
        }

        try {
            AgentTaskView view = agentClient.submit(String.valueOf(id),
                    payload.agentReportType(), payload.data());
            UpdateWrapper<AIReportTask> wrapper = new UpdateWrapper<AIReportTask>()
                    .eq("id", id)
                    .eq("status", AIReportStatus.PENDING.getCode())
                    .set("status", AIReportStatus.RUNNING.getCode())
                    .set("update_time", LocalDateTime.now());
            if (StringUtils.hasText(payload.title())) {
                wrapper.set("title", payload.title());
            }
            taskMapper.update(null, wrapper);
            log.info("AI报告已提交: id={}, reportType={}, articles={}, agentTaskId={}, agentStatus={}",
                    id, task.getReportType(), payload.data().size(),
                    view.getTaskId(), view.getStatus());
        } catch (AIAgentException e) {
            if (e.isRetryable()) {
                log.warn("AI报告提交暂不可用，下轮重试: id={}, {}", id, e.getMessage());
                return;
            }
            markFailed(id, "agent 拒绝任务: " + e.getMessage());
        }
    }

    /**
     * 轮询 agent 任务状态，成功时立即把 ReportDocument 落到本地库
     */
    public void poll(Long id) {
        AIReportTask task = taskMapper.selectById(id);
        if (task == null || task.getStatus() != AIReportStatus.RUNNING.getCode()) {
            return;
        }
        AgentTaskView view;
        try {
            view = agentClient.get(String.valueOf(id));
        } catch (AIAgentException e) {
            if (e.getStatusCode() == 404) {
                markFailed(id, "agent 任务不存在，可能已过期");
            } else {
                log.warn("AI报告轮询失败，下轮重试: id={}, {}", id, e.getMessage());
            }
            return;
        }

        String status = view.getStatus() == null ? "" : view.getStatus().toUpperCase(Locale.ROOT);
        switch (status) {
            case "SUCCEEDED" -> complete(id, view.getDocumentJson());
            case "FAILED" -> markFailed(id, view.getError() == null ? "agent 生成失败" : view.getError());
            case "CANCELED" -> markFailed(id, "agent 已取消");
            default -> {
            }
        }
    }

    /**
     * 超过最大生成时长的任务统一失败，并尽力通知 agent 取消
     */
    public void failTimeoutTasks() {
        List<Long> ids = taskMapper.selectTimeoutIds(properties.getPoll().getMaxDurationMinutes());
        for (Long id : ids) {
            cancelQuietly(id);
            markFailed(id, "生成超时");
            log.warn("AI报告生成超时: id={}", id);
        }
    }

    private void complete(Long id, String documentJson) {
        if (!StringUtils.hasText(documentJson)) {
            markFailed(id, "agent 返回成功但缺少报告内容");
            return;
        }
        String title = null;
        try {
            JSONObject document = JSON.parseObject(documentJson);
            if (document != null) {
                title = document.getString("title");
            }
        } catch (Exception e) {
            log.warn("AI报告标题解析失败: id={}", id);
        }
        log.info("AI报告生成成功: id={}, title={}", id, title);

        UpdateWrapper<AIReportTask> wrapper = new UpdateWrapper<AIReportTask>()
                .eq("id", id)
                .eq("status", AIReportStatus.RUNNING.getCode())
                .set("status", AIReportStatus.SUCCESS.getCode())
                .set("document", documentJson)
                .set("error_msg", null)
                .set("update_time", LocalDateTime.now());
        if (StringUtils.hasText(title)) {
            wrapper.set("title", title);
        }
        taskMapper.update(null, wrapper);
    }

    private void markFailed(Long id, String message) {
        String error = StringUtils.hasText(message) ? message : "生成失败";
        if (error.length() > ERROR_MSG_MAX_LENGTH) {
            error = error.substring(0, ERROR_MSG_MAX_LENGTH);
        }
        int updated = taskMapper.update(null, new UpdateWrapper<AIReportTask>()
                .eq("id", id)
                .in("status", AIReportStatus.PENDING.getCode(), AIReportStatus.RUNNING.getCode())
                .set("status", AIReportStatus.FAILED.getCode())
                .set("error_msg", error)
                .set("update_time", LocalDateTime.now()));
        if (updated > 0) {
            log.warn("AI报告任务失败: id={}, reason={}", id, error);
        }
    }

    private void cancelQuietly(Long id) {
        try {
            agentClient.cancel(String.valueOf(id));
        } catch (Exception e) {
            log.debug("AI报告取消 agent 任务失败: id={}, {}", id, e.getMessage());
        }
    }

    private AIReportTask requireTask(Long id) {
        AIReportTask task = id == null ? null : taskMapper.selectById(id);
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "AI报告任务不存在: " + id);
        }
        return task;
    }

    private AIReportTaskVo toVo(AIReportTask task) {
        AIReportTaskVo vo = new AIReportTaskVo();
        vo.setId(task.getId());
        vo.setReportType(task.getReportType());
        try {
            vo.setReportTypeName(AIReportType.fromCode(task.getReportType()).getDescription());
        } catch (IllegalArgumentException e) {
            vo.setReportTypeName("");
        }
        vo.setTitle(task.getTitle());
        vo.setStatus(task.getStatus());
        vo.setStatusName(AIReportStatus.descriptionOf(task.getStatus()));
        vo.setErrorMsg(task.getErrorMsg());
        vo.setCreateTime(task.getCreateTime());
        vo.setUpdateTime(task.getUpdateTime());
        return vo;
    }
}
