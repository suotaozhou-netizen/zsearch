package com.zst.zsearch.biz.search.importer;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Excel 表头到目标字段的映射，同时兼容中文表头和导出文件的英文/驼峰表头。
 */
public enum ExcelImportColumn {

    TITLE("标题", "title"),
    TEXT("正文", "text"),
    NAME("账号昵称", "用户名", "name"),
    USER_ID("账号ID", "用户ID", "userId"),
    HOME_URL("账号主页链接", "主页链接", "homeUrl"),
    PLATFORM("信源类型", "信息来源", "信息源", "source", "siteId"),
    URL("超链接", "原文链接", "url"),
    CREATED_AT("发布时间", "createdAt", "created_at"),
    CRAWLER_TIME("采集时间", "crawlerTime", "crawler_time"),
    EMOTION("信息属性", "情感类型", "emotion"),
    CONTENT_TYPE("内容类型", "contentType", "content_type"),
    INFORMATION_TYPE("信息类型", "informationType", "information_type"),
    ADDRESS("内容涉及地", "涉及地", "address"),
    OCR("OCR", "ocr"),
    ASR("ASR", "asr"),
    REPOST("转发数", "repostCount", "repost_count"),
    COMMENT("评论数", "commentCount", "comment_count"),
    LIKE("点赞数", "likeCount", "like_count"),
    FOLLOWER("粉丝数", "followerCount", "follower_count"),
    COLLECT("收藏数", "collectCount", "collect_count"),
    IMAGE_LIST("原文图片", "图片链接", "imageList"),
    VIDEO_LIST("原文视频", "视频链接", "videoList");

    private static final Map<String, ExcelImportColumn> LOOKUP = new HashMap<>();

    static {
        for (ExcelImportColumn column : values()) {
            for (String alias : column.aliases) {
                LOOKUP.put(normalize(alias), column);
            }
        }
    }

    private final String[] aliases;

    ExcelImportColumn(String... aliases) {
        this.aliases = aliases;
    }

    static ExcelImportColumn match(String header) {
        if (header == null) {
            return null;
        }
        String key = normalize(header);
        return key.isEmpty() ? null : LOOKUP.get(key);
    }

    private static String normalize(String value) {
        return value.replaceAll("[\\s\\u3000]+", "").toLowerCase(Locale.ROOT);
    }
}