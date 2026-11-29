package com.zst.zsearch.biz.controller;

import com.zst.zsearch.biz.search.importer.ArticleExcelImporter;
import com.zst.zsearch.biz.search.importer.ExcelImportResultVo;
import com.zst.zsearch.common.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@RestController
@RequestMapping("/api/import")
public class ArticleImportController {

    private final ArticleExcelImporter articleExcelImporter;

    public ArticleImportController(ArticleExcelImporter articleExcelImporter) {
        this.articleExcelImporter = articleExcelImporter;
    }

    /**
     * Excel 导入文章到 ES：上限 5 万行，dryRun 只做转换校验不写入
     */
    @PostMapping("/excel")
    public ApiResponse<ExcelImportResultVo> importExcel(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "dryRun", defaultValue = "false") boolean dryRun) {
        log.info("Excel 导入接口参数: fileName={}, size={}B, dryRun={}",
                file.getOriginalFilename(), file.getSize(), dryRun);
        return ApiResponse.success(articleExcelImporter.importExcel(file, dryRun));
    }
}