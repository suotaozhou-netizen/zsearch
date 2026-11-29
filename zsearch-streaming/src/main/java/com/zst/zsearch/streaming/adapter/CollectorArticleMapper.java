package com.zst.zsearch.streaming.adapter;

import com.alibaba.fastjson2.JSONObject;
import com.zst.zsearch.common.enums.SiteId;
import com.zst.zsearch.common.model.RawArticle;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 将采集端（MediaCrawler）原生事件 payload 映射为流水线 RawArticle。
 * 只支持内容类文章；评论、探针在适配层直接跳过。
 */
final class CollectorArticleMapper {

    static final String UNSUPPORTED_PLATFORM = "UNSUPPORTED_PLATFORM";
    static final String PAYLOAD_INVALID = "PAYLOAD_INVALID";

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long EPOCH_MILLIS_THRESHOLD = 100_000_000_000L;
    private static final List<DateTimeFormatter> DATE_TIME_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));

    private CollectorArticleMapper() {
    }

    static Mapped map(String platform, JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        if (payload == null) {
            throw new MappingException(PAYLOAD_INVALID, "payload 不能为空");
        }
        String normalized = platform == null ? "" : platform.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "bili", "bilibili" -> mapBili(payload, crawledAt, kafkaTimestamp);
            case "dy", "douyin" -> mapDouyin(payload, crawledAt, kafkaTimestamp);
            case "xhs", "xiaohongshu" -> mapXiaohongshu(payload, crawledAt, kafkaTimestamp);
            case "wb", "weibo" -> mapWeibo(payload, crawledAt, kafkaTimestamp);
            case "ks", "kuaishou" -> mapKuaishou(payload, crawledAt, kafkaTimestamp);
            case "tieba" -> mapTieba(payload, crawledAt, kafkaTimestamp);
            case "zhihu" -> mapZhihu(payload, crawledAt, kafkaTimestamp);
            default -> throw new MappingException(UNSUPPORTED_PLATFORM, "暂不支持的平台: " + platform);
        };
    }

    private static Mapped mapBili(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        String url = text(payload, "video_url");
        if (!hasText(url)) {
            throw new MappingException(PAYLOAD_INVALID, "bili payload 缺少 video_url");
        }
        String title = text(payload, "title");
        String content = text(payload, "desc");
        if (!hasText(title) && !hasText(content)) {
            throw new MappingException(PAYLOAD_INVALID, "bili payload 的 title 与 desc 不能同时为空");
        }

        long rawVersion = resolveRawVersion(payload, crawledAt, kafkaTimestamp);
        String crawled = resolveCrawledAt(crawledAt, kafkaTimestamp);

        RawArticle article = new RawArticle();
        article.setUrl(url.trim());
        article.setTitle(title);
        article.setText(content);
        article.setName(text(payload, "nickname"));
        article.setSource("bilibili");
        article.setSiteId(String.valueOf(SiteId.BILIBILI.getCode()));
        article.setUserId(text(payload, "creator_hash"));
        applyAvatar(article, text(payload, "avatar"));
        article.setCreatedAt(formatTimestamp(payload.get("create_time")));
        article.setCrawlerTime(crawled);
        article.setLikeCount(toLong(payload.get("liked_count")));
        article.setCommentCount(toLong(payload.get("video_comment")));
        article.setRepostCount(toLong(payload.get("video_share_count")));
        article.setCollectCount(toLong(payload.get("video_favorite_count")));
        article.setRawVersion(rawVersion);

        applyCover(article, text(payload, "video_cover_url"));
        return new Mapped(article, rawVersion, crawled);
    }

    /**
     * 抖音（MediaCrawler dy）字段映射：aweme_url→url、title→title、desc→text、
     * nickname→name、creator_hash→userId、create_time→createdAt、cover_url→imageList，
     * 互动计数 like/comment/share/collected 同名映射。
     */
    private static Mapped mapDouyin(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        String url = text(payload, "aweme_url");
        if (!hasText(url)) {
            throw new MappingException(PAYLOAD_INVALID, "dy payload 缺少 aweme_url");
        }
        String title = text(payload, "title");
        String content = text(payload, "desc");
        if (!hasText(title) && !hasText(content)) {
            throw new MappingException(PAYLOAD_INVALID, "dy payload 的 title 与 desc 不能同时为空");
        }

        long rawVersion = resolveRawVersion(payload, crawledAt, kafkaTimestamp);
        String crawled = resolveCrawledAt(crawledAt, kafkaTimestamp);

        RawArticle article = new RawArticle();
        article.setUrl(url.trim());
        article.setTitle(title);
        article.setText(content);
        article.setName(text(payload, "nickname"));
        article.setSource("douyin");
        article.setSiteId(String.valueOf(SiteId.DOUYIN.getCode()));
        article.setUserId(text(payload, "creator_hash"));
        applyAvatar(article, text(payload, "avatar"));
        article.setCreatedAt(formatTimestamp(payload.get("create_time")));
        article.setCrawlerTime(crawled);
        article.setLikeCount(toLong(payload.get("liked_count")));
        article.setCommentCount(toLong(payload.get("comment_count")));
        article.setRepostCount(toLong(payload.get("share_count")));
        article.setCollectCount(toLong(payload.get("collected_count")));
        article.setRawVersion(rawVersion);

        applyCover(article, text(payload, "cover_url"));
        applyVideoList(article, text(payload, "video_download_url"));
        return new Mapped(article, rawVersion, crawled);
    }

    /**
     * 小红书（MediaCrawler xhs）字段映射：note_url→url（截掉 xsec_token 查询参数，保证 articleId 跨次采集稳定）、
     * title→title、desc→text、nickname→name、creator_hash→userId、time→createdAt、image_list→imageList。
     */
    private static Mapped mapXiaohongshu(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        String url = stripQuery(text(payload, "note_url"));
        if (!hasText(url)) {
            throw new MappingException(PAYLOAD_INVALID, "xhs payload 缺少 note_url");
        }
        String title = text(payload, "title");
        String content = text(payload, "desc");
        if (!hasText(title) && !hasText(content)) {
            throw new MappingException(PAYLOAD_INVALID, "xhs payload 的 title 与 desc 不能同时为空");
        }

        long rawVersion = resolveRawVersion(payload, crawledAt, kafkaTimestamp);
        String crawled = resolveCrawledAt(crawledAt, kafkaTimestamp);

        RawArticle article = new RawArticle();
        article.setUrl(url.trim());
        article.setTitle(title);
        article.setText(content);
        article.setName(text(payload, "nickname"));
        article.setSource("xiaohongshu");
        article.setSiteId(String.valueOf(SiteId.XIAOHONGSHU.getCode()));
        article.setUserId(text(payload, "creator_hash"));
        applyAvatar(article, text(payload, "avatar"));
        article.setCreatedAt(formatTimestamp(payload.get("time")));
        article.setCrawlerTime(crawled);
        article.setLikeCount(toLong(payload.get("liked_count")));
        article.setCommentCount(toLong(payload.get("comment_count")));
        article.setRepostCount(toLong(payload.get("share_count")));
        article.setCollectCount(toLong(payload.get("collected_count")));
        article.setRawVersion(rawVersion);

        applyImageCsv(article, text(payload, "image_list"));
        applyVideoList(article, text(payload, "video_url"));
        return new Mapped(article, rawVersion, crawled);
    }

    /**
     * 微博（MediaCrawler wb）字段映射：note_url→url、content→text、nickname→name、
     * creator_hash→userId、create_time→createdAt、liked_count/comments_count/shared_count→互动计数。
     */
    private static Mapped mapWeibo(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        String url = text(payload, "note_url");
        if (!hasText(url)) {
            throw new MappingException(PAYLOAD_INVALID, "wb payload 缺少 note_url");
        }
        String content = text(payload, "content");
        if (!hasText(content)) {
            throw new MappingException(PAYLOAD_INVALID, "wb payload 的 content 不能为空");
        }

        long rawVersion = resolveRawVersion(payload, crawledAt, kafkaTimestamp);
        String crawled = resolveCrawledAt(crawledAt, kafkaTimestamp);

        RawArticle article = new RawArticle();
        article.setUrl(url.trim());
        article.setText(content);
        article.setName(text(payload, "nickname"));
        article.setSource("weibo");
        article.setSiteId(String.valueOf(SiteId.WEIBO.getCode()));
        article.setUserId(text(payload, "creator_hash"));
        applyAvatar(article, text(payload, "avatar"));
        article.setCreatedAt(formatTimestamp(payload.get("create_time")));
        article.setCrawlerTime(crawled);
        article.setLikeCount(toLong(payload.get("liked_count")));
        article.setCommentCount(toLong(payload.get("comments_count")));
        article.setRepostCount(toLong(payload.get("shared_count")));
        article.setRawVersion(rawVersion);
        return new Mapped(article, rawVersion, crawled);
    }

    /**
     * 快手（MediaCrawler ks）字段映射：video_url→url、title/desc 同名映射、
     * nickname→name、creator_hash→userId、create_time→createdAt、video_cover_url→imageList。
     */
    private static Mapped mapKuaishou(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        String url = text(payload, "video_url");
        if (!hasText(url)) {
            throw new MappingException(PAYLOAD_INVALID, "ks payload 缺少 video_url");
        }
        String title = text(payload, "title");
        String content = text(payload, "desc");
        if (!hasText(title) && !hasText(content)) {
            throw new MappingException(PAYLOAD_INVALID, "ks payload 的 title 与 desc 不能同时为空");
        }

        long rawVersion = resolveRawVersion(payload, crawledAt, kafkaTimestamp);
        String crawled = resolveCrawledAt(crawledAt, kafkaTimestamp);

        RawArticle article = new RawArticle();
        article.setUrl(url.trim());
        article.setTitle(title);
        article.setText(content);
        article.setName(text(payload, "nickname"));
        article.setSource("kuaishou");
        article.setSiteId(String.valueOf(SiteId.KUAISHOU.getCode()));
        article.setUserId(text(payload, "creator_hash"));
        applyAvatar(article, text(payload, "avatar"));
        article.setCreatedAt(formatTimestamp(payload.get("create_time")));
        article.setCrawlerTime(crawled);
        article.setLikeCount(toLong(payload.get("liked_count")));
        article.setRawVersion(rawVersion);

        applyCover(article, text(payload, "video_cover_url"));
        applyVideoList(article, text(payload, "video_play_url"));
        return new Mapped(article, rawVersion, crawled);
    }

    /**
     * 贴吧（MediaCrawler tieba）字段映射：note_url→url、title/desc 同名映射、
     * user_nickname→name、creator_hash→userId、publish_time（"yyyy-MM-dd HH:mm[:ss]"）→createdAt、
     * total_replay_num→commentCount。
     */
    private static Mapped mapTieba(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        String url = text(payload, "note_url");
        if (!hasText(url)) {
            throw new MappingException(PAYLOAD_INVALID, "tieba payload 缺少 note_url");
        }
        String title = text(payload, "title");
        String content = text(payload, "desc");
        if (!hasText(title) && !hasText(content)) {
            throw new MappingException(PAYLOAD_INVALID, "tieba payload 的 title 与 desc 不能同时为空");
        }

        long rawVersion = resolveRawVersion(payload, crawledAt, kafkaTimestamp);
        String crawled = resolveCrawledAt(crawledAt, kafkaTimestamp);

        RawArticle article = new RawArticle();
        article.setUrl(url.trim());
        article.setTitle(title);
        article.setText(content);
        article.setName(text(payload, "user_nickname"));
        article.setSource("tieba");
        article.setSiteId(String.valueOf(SiteId.TIEBA.getCode()));
        article.setUserId(text(payload, "creator_hash"));
        applyAvatar(article, text(payload, "avatar"));
        article.setCreatedAt(formatDateTime(payload.get("publish_time")));
        article.setCrawlerTime(crawled);
        article.setCommentCount(toLong(payload.get("total_replay_num")));
        article.setRawVersion(rawVersion);
        return new Mapped(article, rawVersion, crawled);
    }

    /**
     * 知乎（MediaCrawler zhihu）字段映射：content_url→url、title→title、content_text（缺省回退 desc）→text、
     * user_nickname→name、creator_hash→userId、created_time→createdAt、
     * voteup_count→likeCount、comment_count→commentCount。
     */
    private static Mapped mapZhihu(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        String url = text(payload, "content_url");
        if (!hasText(url)) {
            throw new MappingException(PAYLOAD_INVALID, "zhihu payload 缺少 content_url");
        }
        String title = text(payload, "title");
        String content = firstNonBlank(text(payload, "content_text"), text(payload, "desc"));
        if (!hasText(title) && !hasText(content)) {
            throw new MappingException(PAYLOAD_INVALID, "zhihu payload 的 title 与正文不能同时为空");
        }

        long rawVersion = resolveRawVersion(payload, crawledAt, kafkaTimestamp);
        String crawled = resolveCrawledAt(crawledAt, kafkaTimestamp);

        RawArticle article = new RawArticle();
        article.setUrl(url.trim());
        article.setTitle(title);
        article.setText(content);
        article.setName(text(payload, "user_nickname"));
        article.setSource("zhihu");
        article.setSiteId(String.valueOf(SiteId.ZHIHU.getCode()));
        article.setUserId(text(payload, "creator_hash"));
        applyAvatar(article, text(payload, "avatar"));
        article.setCreatedAt(formatTimestamp(payload.get("created_time")));
        article.setCrawlerTime(crawled);
        article.setLikeCount(toLong(payload.get("voteup_count")));
        article.setCommentCount(toLong(payload.get("comment_count")));
        article.setRawVersion(rawVersion);
        return new Mapped(article, rawVersion, crawled);
    }

    private static void applyCover(RawArticle article, String cover) {
        if (!hasText(cover)) {
            return;
        }
        List<String> images = new ArrayList<>();
        images.add(cover.trim());
        article.setImageList(images);
    }

    private static void applyAvatar(RawArticle article, String avatar) {
        if (hasText(avatar)) {
            article.setAvatar(avatar.trim());
        }
    }

    private static void applyImageCsv(RawArticle article, String imageCsv) {
        List<String> images = splitCsv(imageCsv);
        if (!images.isEmpty()) {
            article.setImageList(images);
        }
    }

    private static void applyVideoList(RawArticle article, String videoCsv) {
        List<String> videos = splitCsv(videoCsv);
        if (!videos.isEmpty()) {
            article.setVideoList(videos);
        }
    }

    private static List<String> splitCsv(String csv) {
        // 必须返回可变集合：Flink PojoSerializer 会用 Kryo 复制 List 字段（copy 时重新 add）
        List<String> values = new ArrayList<>();
        if (!hasText(csv)) {
            return values;
        }
        for (String value : csv.split(",")) {
            String trimmed = value.trim();
            if (!trimmed.isEmpty()) {
                values.add(trimmed);
            }
        }
        return values;
    }

    private static String stripQuery(String url) {
        if (url == null) {
            return null;
        }
        int query = url.indexOf('?');
        return query < 0 ? url : url.substring(0, query);
    }

    private static String firstNonBlank(String first, String second) {
        return hasText(first) ? first : second;
    }

    private static long resolveRawVersion(JSONObject payload, Long crawledAt, long kafkaTimestamp) {
        return firstPositive(
                nullToZero(toLong(payload.get("last_modify_ts"))),
                crawledAt == null ? 0L : crawledAt,
                kafkaTimestamp);
    }

    private static String resolveCrawledAt(Long crawledAt, long kafkaTimestamp) {
        return isoFromMillis(crawledAt != null && crawledAt > 0 ? crawledAt : kafkaTimestamp);
    }

    private static long nullToZero(Long value) {
        return value == null ? 0L : value;
    }

    private static long firstPositive(long... values) {
        for (long value : values) {
            if (value > 0) {
                return value;
            }
        }
        throw new MappingException(PAYLOAD_INVALID, "无法确定 rawVersion");
    }

    private static String formatTimestamp(Object value) {
        Long raw = toLong(value);
        if (raw == null || raw <= 0) {
            return null;
        }
        long millis = raw < EPOCH_MILLIS_THRESHOLD ? raw * 1000 : raw;
        return isoFromMillis(millis);
    }

    private static String formatDateTime(Object value) {
        if (value == null) {
            return null;
        }
        String raw = value.toString().trim();
        if (raw.isEmpty()) {
            return null;
        }
        Long numeric = toLong(raw);
        if (numeric != null) {
            return formatTimestamp(numeric);
        }
        for (DateTimeFormatter formatter : DATE_TIME_FORMATTERS) {
            try {
                return LocalDateTime.parse(raw, formatter).atZone(ZONE).toOffsetDateTime().toString();
            } catch (DateTimeParseException ignored) {
                // 尝试下一个格式
            }
        }
        try {
            return LocalDate.parse(raw, DateTimeFormatter.ISO_LOCAL_DATE)
                    .atStartOfDay(ZONE).toOffsetDateTime().toString();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String isoFromMillis(long millis) {
        return OffsetDateTime.ofInstant(Instant.ofEpochMilli(millis), ZONE).toString();
    }

    private static String text(JSONObject payload, String key) {
        Object value = payload.get(key);
        return value == null ? null : value.toString();
    }

    static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    record Mapped(RawArticle article, long rawVersion, String crawledAt) {
    }

    static final class MappingException extends RuntimeException {

        private final String type;

        MappingException(String type, String message) {
            super(message);
            this.type = type;
        }

        String type() {
            return type;
        }
    }
}
