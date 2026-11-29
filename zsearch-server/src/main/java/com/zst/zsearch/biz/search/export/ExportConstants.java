package com.zst.zsearch.biz.search.export;

import org.springframework.http.ContentDisposition;

import java.nio.charset.StandardCharsets;

public final class ExportConstants {

    public static final String FILE_SUFFIX = ".xlsx";

    public static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    /**
     * 实时导出上限（选中/当前页/前1000条）
     */
    public static final int MAX_REALTIME_ROWS = 1_000;

    /**
     * 离线导出上限
     */
    public static final int MAX_OFFLINE_ROWS = 100_000;

    /**
     * 离线导出单次 search_after 扫描批量
     */
    public static final int SCAN_BATCH_SIZE = 2_000;

    /**
     * 离线导出本地临时文件前缀，生成后上传 MinIO，本地文件即删
     */
    public static final String TEMP_FILE_PREFIX = "zsearch-export-";

    private ExportConstants() {
    }

    public static String contentDisposition(String fileName) {
        return ContentDisposition.attachment()
                .filename(fileName, StandardCharsets.UTF_8)
                .build()
                .toString();
    }
}