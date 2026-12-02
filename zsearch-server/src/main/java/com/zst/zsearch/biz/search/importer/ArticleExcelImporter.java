package com.zst.zsearch.biz.search.importer;

import cn.hutool.crypto.digest.DigestUtil;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.ErrorCause;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import com.zst.zsearch.common.enums.ContentType;
import com.zst.zsearch.common.enums.InformationType;
import com.zst.zsearch.common.enums.SiteId;
import com.zst.zsearch.common.text.TextNormalizer;
import com.zst.zsearch.es.config.EsProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.DateUtil;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

@Slf4j
@Service
public class ArticleExcelImporter {

    public static final int MAX_IMPORT_ROWS = 50_000;

    private static final int BULK_BATCH_SIZE = 500;
    private static final int MAX_ERRORS = 50;
    private static final int PROGRESS_LOG_EVERY_BATCHES = 10;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter ES_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    private static final List<DateTimeFormatter> DATE_TIME_FORMATS = List.of(
            DateTimeFormatter.ofPattern("yyyy-M-d H:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-M-d H:mm"),
            DateTimeFormatter.ofPattern("yyyy/M/d H:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy/M/d H:mm")
    );
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("yyyy-M-d"),
            DateTimeFormatter.ofPattern("yyyy/M/d")
    );
    private static final Map<SiteId, String> SOURCE_BY_SITE = Map.of(
            SiteId.DOUYIN, "douyin",
            SiteId.XIAOHONGSHU, "xiaohongshu",
            SiteId.BILIBILI, "bilibili",
            SiteId.WEIBO, "weibo",
            SiteId.TOUTIAO, "toutiao",
            SiteId.KUAISHOU, "kuaishou",
            SiteId.TIEBA, "tieba",
            SiteId.ZHIHU, "zhihu"
    );
    private static final TimeZone ZONE_TIME_ZONE = TimeZone.getTimeZone(ZONE);

    private final ElasticsearchClient client;
    private final EsProperties properties;

    public ArticleExcelImporter(ElasticsearchClient client, EsProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    public ExcelImportResultVo importExcel(MultipartFile file, boolean dryRun) {
        validateFile(file);
        long startedAt = System.currentTimeMillis();
        Path tempFile = null;
        try {
            try {
                tempFile = Files.createTempFile("zsearch-import-", ".xlsx");
                file.transferTo(tempFile);
            } catch (IOException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Excel 文件写入临时目录失败", e);
            }
            log.info("Excel 导入开始: fileName={}, size={}B, dryRun={}",
                    file.getOriginalFilename(), file.getSize(), dryRun);

            ScanResult scan = scan(tempFile);
            Map<Integer, ExcelImportColumn> columns = mapColumns(scan.header);
            ImportContext context = new ImportContext(scan.rowCount, scan.headerRow, columns, dryRun);
            streamRows(tempFile, context);
            context.flush();
            if (!dryRun && context.imported > 0) {
                refreshIndex();
            }

            ExcelImportResultVo result = new ExcelImportResultVo(scan.rowCount, context.validRows,
                    dryRun ? 0 : context.imported, context.failed,
                    System.currentTimeMillis() - startedAt, List.copyOf(context.errors));
            log.info("Excel 导入完成: fileName={}, total={}, valid={}, imported={}, failed={}, dryRun={}, cost={}ms",
                    file.getOriginalFilename(), result.getTotalRows(), result.getValidRows(),
                    result.getImported(), result.getFailed(), dryRun, result.getElapsedMs());
            return result;
        } finally {
            deleteQuietly(tempFile);
        }
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请上传 Excel 文件");
        }
        String extension = StringUtils.getFilenameExtension(file.getOriginalFilename());
        if (extension == null || !"xlsx".equalsIgnoreCase(extension)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "仅支持 .xlsx 格式的 Excel 文件");
        }
    }

    private ScanResult scan(Path file) {
        ScanResult result = new ScanResult();
        try {
            XlsxSheetStreamer.stream(file, (rowNumber, cells) -> {
                List<String> values = normalizeCells(cells);
                if (result.headerRow < 0) {
                    if (isBlankRow(values)) {
                        return;
                    }
                    result.headerRow = rowNumber;
                    result.header = values;
                    return;
                }
                if (!isBlankRow(values)) {
                    result.rowCount++;
                }
            });
        } catch (Exception e) {
            throw parseFailure(e);
        }
        if (result.headerRow < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Excel 中没有数据");
        }
        if (result.rowCount == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Excel 中没有可导入的数据行");
        }
        if (result.rowCount > MAX_IMPORT_ROWS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "最多支持导入 " + MAX_IMPORT_ROWS + " 条，当前 " + result.rowCount + " 条，请拆分文件后重试");
        }
        return result;
    }

    private Map<Integer, ExcelImportColumn> mapColumns(List<String> header) {
        Map<Integer, ExcelImportColumn> columns = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            ExcelImportColumn column = ExcelImportColumn.match(header.get(i));
            if (column != null) {
                columns.putIfAbsent(i, column);
            }
        }
        if (!columns.containsValue(ExcelImportColumn.PLATFORM)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少必需列: 信源类型");
        }
        if (!columns.containsValue(ExcelImportColumn.TITLE) && !columns.containsValue(ExcelImportColumn.TEXT)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少必需列: 标题或正文");
        }
        return columns;
    }

    private void streamRows(Path file, ImportContext context) {
        try {
            XlsxSheetStreamer.stream(file, (rowNumber, cells) -> {
                if (rowNumber <= context.headerRow) {
                    return;
                }
                List<String> values = normalizeCells(cells);
                if (!isBlankRow(values)) {
                    context.process(rowNumber, values);
                }
            });
        } catch (Exception e) {
            ResponseStatusException statusException = findStatusException(e);
            if (statusException != null) {
                throw statusException;
            }
            log.error("Excel 导入读取中断: imported={}, message={}", context.imported, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Excel 读取中断（已导入 " + context.imported + " 条），请检查文件后重试", e);
        }
    }

    private Map<String, Object> buildDocument(List<String> cells, Map<Integer, ExcelImportColumn> columns) {
        // 同一字段可能匹配多列（如 信源类型 / 信息源），按列顺序优先取第一个非空值
        Map<ExcelImportColumn, String> values = new EnumMap<>(ExcelImportColumn.class);
        for (Map.Entry<Integer, ExcelImportColumn> entry : columns.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .toList()) {
            String value = cell(cells, entry.getKey());
            String existing = values.get(entry.getValue());
            if (existing == null || (!StringUtils.hasText(existing) && StringUtils.hasText(value))) {
                values.put(entry.getValue(), value);
            }
        }

        String title = TextNormalizer.toSimplified(values.get(ExcelImportColumn.TITLE));
        String text = TextNormalizer.toSimplified(values.get(ExcelImportColumn.TEXT));
        if (!StringUtils.hasText(title) && !StringUtils.hasText(text)) {
            throw new IllegalArgumentException("标题和正文均为空");
        }
        if (!StringUtils.hasText(title)) {
            title = abbreviate(text, 50);
        }

        SiteId site = resolveSite(values.get(ExcelImportColumn.PLATFORM));
        String url = values.get(ExcelImportColumn.URL);
        String createdRaw = values.get(ExcelImportColumn.CREATED_AT);
        String crawlerRaw = values.get(ExcelImportColumn.CRAWLER_TIME);
        String createdIso = parseDateTime(createdRaw, "发布时间");
        String crawlerIso = parseDateTime(crawlerRaw, "采集时间");

        Long repost = parseCount(values.get(ExcelImportColumn.REPOST), "转发数");
        Long comment = parseCount(values.get(ExcelImportColumn.COMMENT), "评论数");
        Long like = parseCount(values.get(ExcelImportColumn.LIKE), "点赞数");
        Long follower = parseCount(values.get(ExcelImportColumn.FOLLOWER), "粉丝数");
        Long collect = parseCount(values.get(ExcelImportColumn.COLLECT), "收藏数");

        String idSource = StringUtils.hasText(url)
                ? url
                : title + '\u0001' + nullToEmpty(createdRaw) + '\u0001' + abbreviate(text, 200);

        Map<String, Object> document = new LinkedHashMap<>();
        document.put("id", DigestUtil.md5Hex(idSource));
        document.put("title", title);
        putIfText(document, "text", text);
        putIfText(document, "name", TextNormalizer.toSimplified(values.get(ExcelImportColumn.NAME)));
        document.put("source", SOURCE_BY_SITE.get(site));
        putIfText(document, "url", url);
        putIfText(document, "homeUrl", values.get(ExcelImportColumn.HOME_URL));
        document.put("siteId", String.valueOf(site.getCode()));
        putIfText(document, "userId", values.get(ExcelImportColumn.USER_ID));

        List<String> imageList = splitLinks(values.get(ExcelImportColumn.IMAGE_LIST));
        if (imageList != null) {
            document.put("imageList", imageList);
        }
        List<String> videoList = splitLinks(values.get(ExcelImportColumn.VIDEO_LIST));
        if (videoList != null) {
            document.put("videoList", videoList);
        }
        document.put("content_type", resolveContentType(
                values.get(ExcelImportColumn.CONTENT_TYPE), imageList, videoList));
        document.put("information_type", resolveInformationType(
                values.get(ExcelImportColumn.INFORMATION_TYPE)));
        List<String> address = splitLinks(values.get(ExcelImportColumn.ADDRESS));
        if (address != null) {
            document.put("address", address.stream().map(TextNormalizer::toSimplified).toList());
        }

        if (createdIso != null) {
            document.put("created_at", createdIso);
        }
        if (crawlerIso != null) {
            document.put("crawler_time", crawlerIso);
        }
        putIfText(document, "emotion", TextNormalizer.toSimplified(values.get(ExcelImportColumn.EMOTION)));
        putIfText(document, "ocr", TextNormalizer.toSimplified(values.get(ExcelImportColumn.OCR)));
        putIfText(document, "asr", TextNormalizer.toSimplified(values.get(ExcelImportColumn.ASR)));

        if (repost != null) {
            document.put("repost_count", repost);
        }
        if (comment != null) {
            document.put("comment_count", comment);
        }
        if (like != null) {
            document.put("like_count", like);
        }
        if (follower != null) {
            document.put("follower_count", follower);
        }
        if (collect != null) {
            document.put("collect_count", collect);
        }
        if (repost != null || comment != null || like != null || collect != null) {
            document.put("interaction_count",
                    zero(repost) + zero(comment) + zero(like) + zero(collect));
        }

        if (StringUtils.hasText(text)) {
            document.put("text_length", text.length());
            document.put("content_hash", DigestUtil.sha256Hex(text));
        }
        document.put("raw_version", resolveRawVersion(createdIso, crawlerIso));
        document.put("pipeline_version", 2);
        document.put("indexed_at", ZonedDateTime.now(ZONE).format(ES_DATE_TIME));
        return document;
    }

    private Integer resolveContentType(String raw, List<String> imageList, List<String> videoList) {
        if (StringUtils.hasText(raw)) {
            String value = raw.trim();
            Integer code = value.matches("\\d{1,2}") ? Integer.parseInt(value) : null;
            ContentType type = code == null ? null : ContentType.fromCodeOrNull(code);
            if (type == null) {
                type = Arrays.stream(ContentType.values())
                        .filter(item -> item.getLabel().equals(value))
                        .findFirst()
                        .orElse(null);
            }
            if (type == null) {
                throw new IllegalArgumentException("无法识别的内容类型: " + raw);
            }
            return type.getCode();
        }
        if (videoList != null && !videoList.isEmpty()) {
            return ContentType.VIDEO.getCode();
        }
        if (imageList != null && !imageList.isEmpty()) {
            return ContentType.IMAGE_TEXT.getCode();
        }
        return ContentType.TEXT.getCode();
    }

    private Integer resolveInformationType(String raw) {
        if (!StringUtils.hasText(raw)) {
            return InformationType.ORIGINAL.getCode();
        }
        String value = raw.trim();
        Integer code = value.matches("\\d{1,2}") ? Integer.parseInt(value) : null;
        InformationType type = code == null ? null : InformationType.fromCodeOrNull(code);
        if (type == null) {
            type = Arrays.stream(InformationType.values())
                    .filter(item -> item.getLabel().equals(value))
                    .findFirst()
                    .orElse(null);
        }
        if (type == null) {
            throw new IllegalArgumentException("无法识别的信息类型: " + raw);
        }
        return type.getCode();
    }

    private SiteId resolveSite(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException("信源类型为空");
        }
        if (value.matches("\\d{1,2}")) {
            SiteId site = SiteId.fromCodeOrNull(Integer.parseInt(value));
            if (site != null) {
                return site;
            }
        }
        String lower = value.toLowerCase(Locale.ROOT);
        for (SiteId site : SiteId.values()) {
            if (value.contains(site.getDescription()) || lower.contains(SOURCE_BY_SITE.get(site))) {
                return site;
            }
        }
        throw new IllegalArgumentException("无法识别的信源类型: " + value);
    }

    private String parseDateTime(String raw, String column) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String value = raw.trim();
        if (value.matches("\\d{13}")) {
            return formatInstant(Instant.ofEpochMilli(Long.parseLong(value)));
        }
        if (value.matches("\\d{5}(\\.\\d+)?")) {
            double serial = Double.parseDouble(value);
            if (DateUtil.isValidExcelDate(serial)) {
                return formatInstant(DateUtil.getJavaDate(serial, false, ZONE_TIME_ZONE).toInstant());
            }
        }
        try {
            return OffsetDateTime.parse(value).atZoneSameInstant(ZONE).format(ES_DATE_TIME);
        } catch (DateTimeParseException ignored) {
            // 继续尝试本地时间格式
        }
        try {
            return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(ZONE).format(ES_DATE_TIME);
        } catch (DateTimeParseException ignored) {
            // 继续尝试常见日期格式
        }
        for (DateTimeFormatter formatter : DATE_TIME_FORMATS) {
            try {
                return LocalDateTime.parse(value, formatter).atZone(ZONE).format(ES_DATE_TIME);
            } catch (DateTimeParseException ignored) {
                // 尝试下一个格式
            }
        }
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                return LocalDate.parse(value, formatter).atStartOfDay(ZONE).format(ES_DATE_TIME);
            } catch (DateTimeParseException ignored) {
                // 尝试下一个格式
            }
        }
        throw new IllegalArgumentException(column + "格式无法识别: " + raw);
    }

    private Long parseCount(String raw, String column) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String value = raw.trim().replace(",", "").replace("，", "");
        long multiplier = 1L;
        if (value.endsWith("万") || value.endsWith("w") || value.endsWith("W")) {
            multiplier = 10_000L;
            value = value.substring(0, value.length() - 1);
        } else if (value.endsWith("亿")) {
            multiplier = 100_000_000L;
            value = value.substring(0, value.length() - 1);
        } else if (value.endsWith("k") || value.endsWith("K")) {
            multiplier = 1_000L;
            value = value.substring(0, value.length() - 1);
        }
        try {
            double number = Double.parseDouble(value.trim());
            if (number < 0) {
                throw new NumberFormatException("negative");
            }
            return Math.round(number * multiplier);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(column + "格式无法识别: " + raw);
        }
    }

    private long resolveRawVersion(String createdIso, String crawlerIso) {
        String source = crawlerIso != null ? crawlerIso : createdIso;
        if (source != null) {
            return OffsetDateTime.parse(source).toInstant().toEpochMilli();
        }
        return System.currentTimeMillis();
    }

    private String formatInstant(Instant instant) {
        return instant.atZone(ZONE).format(ES_DATE_TIME);
    }

    private List<String> splitLinks(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        List<String> links = Arrays.stream(raw.split("[\\r\\n,，;；]+"))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
        return links.isEmpty() ? null : links;
    }

    private static void putIfText(Map<String, Object> document, String field, String value) {
        if (StringUtils.hasText(value)) {
            document.put(field, value);
        }
    }

    private static long zero(Long value) {
        return value == null ? 0L : value;
    }

    private static String abbreviate(String value, int maxLength) {
        String compact = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return compact.length() <= maxLength ? compact : compact.substring(0, maxLength);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String cell(List<String> cells, int index) {
        if (index >= cells.size()) {
            return "";
        }
        String value = cells.get(index);
        return value == null ? "" : value.trim();
    }

    private static List<String> normalizeCells(List<String> cells) {
        List<String> values = new ArrayList<>(cells.size());
        for (String cell : cells) {
            values.add(cell == null ? "" : cell.trim());
        }
        return values;
    }

    private static boolean isBlankRow(List<String> cells) {
        for (String cell : cells) {
            if (StringUtils.hasText(cell)) {
                return false;
            }
        }
        return true;
    }

    private ResponseStatusException parseFailure(Exception e) {
        log.warn("Excel 解析失败: message={}", e.getMessage());
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Excel 解析失败，请确认文件为有效的 .xlsx 文件", e);
    }

    private static ResponseStatusException findStatusException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ResponseStatusException statusException) {
                return statusException;
            }
            current = current.getCause();
        }
        return null;
    }

    private void refreshIndex() {
        try {
            client.indices().refresh(r -> r.index(properties.getIndexName()));
        } catch (Exception e) {
            log.warn("Excel 导入后刷新索引失败: index={}, message={}",
                    properties.getIndexName(), e.getMessage());
        }
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("临时导入文件删除失败: file={}, message={}", file, e.getMessage());
        }
    }

    private record IndexedDoc(int row, String id, Map<String, Object> document) {
    }

    private static final class ScanResult {
        private int headerRow = -1;
        private List<String> header = List.of();
        private int rowCount;
    }

    private final class ImportContext {

        private final int totalRows;
        private final int headerRow;
        private final Map<Integer, ExcelImportColumn> columns;
        private final boolean dryRun;
        private final Set<String> seenIds = new HashSet<>();
        private final List<IndexedDoc> pending = new ArrayList<>(BULK_BATCH_SIZE);
        private final List<ExcelImportResultVo.RowErrorVo> errors = new ArrayList<>();
        private int validRows;
        private int failed;
        private int imported;
        private int batches;

        private ImportContext(int totalRows, int headerRow, Map<Integer, ExcelImportColumn> columns,
                              boolean dryRun) {
            this.totalRows = totalRows;
            this.headerRow = headerRow;
            this.columns = columns;
            this.dryRun = dryRun;
        }

        private void process(int rowNumber, List<String> cells) {
            Map<String, Object> document;
            try {
                document = buildDocument(cells, columns);
            } catch (IllegalArgumentException e) {
                addError(rowNumber, e.getMessage());
                return;
            }
            String id = (String) document.get("id");
            if (!seenIds.add(id)) {
                addError(rowNumber, "记录重复，已跳过");
                return;
            }
            validRows++;
            pending.add(new IndexedDoc(rowNumber, id, document));
            if (pending.size() >= BULK_BATCH_SIZE) {
                flush();
            }
        }

        private void flush() {
            if (pending.isEmpty()) {
                return;
            }
            if (dryRun) {
                pending.clear();
                return;
            }
            String index = properties.getIndexName();
            BulkRequest.Builder request = new BulkRequest.Builder();
            for (IndexedDoc doc : pending) {
                request.operations(op -> op.index(item -> item
                        .index(index)
                        .id(doc.id())
                        .document(doc.document())));
            }
            try {
                BulkResponse response = client.bulk(request.build());
                List<BulkResponseItem> items = response.items();
                for (int i = 0; i < items.size(); i++) {
                    BulkResponseItem item = items.get(i);
                    if (item.error() != null) {
                        addError(pending.get(i).row(), "ES 写入失败: " + errorReason(item.error()));
                    } else {
                        imported++;
                    }
                }
                batches++;
                if (batches % PROGRESS_LOG_EVERY_BATCHES == 0) {
                    log.info("Excel 导入进度: index={}, processed={}/{}",
                            index, imported + failed, totalRows);
                }
            } catch (ElasticsearchException e) {
                log.error("Excel 导入写入失败: index={}, message={}", index, e.getMessage());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Elasticsearch 写入失败: " + e.getMessage(), e);
            } catch (IOException e) {
                log.error("Excel 导入连接失败: index={}, message={}", index, e.getMessage());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Elasticsearch 连接失败", e);
            } finally {
                pending.clear();
            }
        }

        private void addError(int row, String message) {
            failed++;
            if (errors.size() < MAX_ERRORS) {
                String detail = message == null ? "未知错误" : message;
                errors.add(new ExcelImportResultVo.RowErrorVo(row,
                        detail.length() > 300 ? detail.substring(0, 300) : detail));
            }
        }

        private String errorReason(ErrorCause error) {
            String reason = error.reason();
            return StringUtils.hasText(reason) ? reason : String.valueOf(error);
        }
    }
}