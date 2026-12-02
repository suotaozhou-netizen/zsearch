package com.zst.zsearch.biz.controller;

import com.zst.zsearch.biz.model.dto.AIReportQueryDto;
import com.zst.zsearch.biz.model.vo.AIReportTaskVo;
import com.zst.zsearch.biz.service.AIReportService;
import com.zst.zsearch.common.ApiResponse;
import com.zst.zsearch.common.PageVo;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Slf4j
@RestController
@RequestMapping("/api/aiReport")
public class AIReportController {

    private final AIReportService aiReportService;

    public AIReportController(AIReportService aiReportService) {
        this.aiReportService = aiReportService;
    }

    /**
     * 创建 AI 简报：参数 id 为文章 id
     */
    @PostMapping("/simpleReport")
    public ApiResponse<AIReportTaskVo> simpleReport(@RequestParam String id) {
        log.info("AI简报创建参数: id={}", id);
        return ApiResponse.success(aiReportService.createSimpleReport(id));
    }

    @PostMapping("/list")
    public ApiResponse<PageVo<AIReportTaskVo>> list(@Valid @RequestBody AIReportQueryDto query) {
        return ApiResponse.success(aiReportService.list(query));
    }

    /**
     * 报告详情：包含 agent 生成的 ReportDocument JSON，供前端预览
     */
    @GetMapping("/detail")
    public ApiResponse<AIReportTaskVo> detail(@RequestParam Long id) {
        return ApiResponse.success(aiReportService.detail(id));
    }

    @GetMapping("/download")
    public void download(@RequestParam Long id, HttpServletResponse response) throws IOException {
        AIReportService.ReportDownload file = aiReportService.download(id);
        response.setContentType("text/markdown;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(file.filename(), StandardCharsets.UTF_8)
                .build()
                .toString());
        response.getWriter().write(file.content());
    }

    /**
     * 软删除：进行中的任务会尽力通知 agent 取消
     */
    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestParam Long id) {
        aiReportService.delete(id);
        return ApiResponse.success();
    }
}
