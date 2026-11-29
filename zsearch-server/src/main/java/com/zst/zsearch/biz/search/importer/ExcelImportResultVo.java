package com.zst.zsearch.biz.search.importer;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

@Getter
@AllArgsConstructor
public class ExcelImportResultVo {

    /**
     * 数据行总数（不含表头与空行）
     */
    private final int totalRows;

    /**
     * 转换成功、准备写入的行数
     */
    private final int validRows;

    /**
     * 实际写入 ES 的成功行数（dryRun 时为 0）
     */
    private final int imported;

    /**
     * 转换失败 + 写入失败 + 重复跳过的行数
     */
    private final int failed;

    private final long elapsedMs;

    private final List<RowErrorVo> errors;

    @Getter
    @AllArgsConstructor
    public static class RowErrorVo {
        private final int row;
        private final String message;
    }
}