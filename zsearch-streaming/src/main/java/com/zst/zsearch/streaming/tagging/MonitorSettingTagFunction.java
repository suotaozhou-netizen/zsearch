package com.zst.zsearch.streaming.tagging;

import com.zst.zsearch.common.model.ArticleIndexDocument;
import com.zst.zsearch.common.tagging.MonitorSettingSnapshot;
import com.zst.zsearch.streaming.model.IngestRecord;
import lombok.extern.slf4j.Slf4j;
import org.apache.flink.api.common.state.BroadcastState;
import org.apache.flink.api.common.state.MapStateDescriptor;
import org.apache.flink.api.common.state.ReadOnlyBroadcastState;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.metrics.Counter;
import org.apache.flink.streaming.api.functions.co.BroadcastProcessFunction;
import org.apache.flink.util.Collector;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 消费监测方案快照广播态，对富化后的文档执行 Aho-Corasick 打标，写入 setting_tags。
 */
@Slf4j
public class MonitorSettingTagFunction
        extends BroadcastProcessFunction<IngestRecord, MonitorSettingSnapshot, IngestRecord> {

    public static final MapStateDescriptor<Long, SettingTagRule> RULES =
            new MapStateDescriptor<>("monitor-setting-tag-rules", Long.class, SettingTagRule.class);

    private transient Counter taggedCounter;

    @Override
    public void open(Configuration parameters) {
        taggedCounter = getRuntimeContext().getMetricGroup().counter("recordsTagged");
    }

    @Override
    public void processElement(IngestRecord record, ReadOnlyContext ctx, Collector<IngestRecord> out)
            throws Exception {
        ArticleIndexDocument document = record.getDocument();
        if (document == null) {
            out.collect(record);
            return;
        }
        ReadOnlyBroadcastState<Long, SettingTagRule> rules = ctx.getBroadcastState(RULES);
        String text = taggingText(document);
        List<String> tags = new ArrayList<>();
        for (Map.Entry<Long, SettingTagRule> entry : rules.immutableEntries()) {
            if (entry.getValue().matches(text)) {
                tags.add(String.valueOf(entry.getValue().getSettingId()));
            }
        }
        if (!tags.isEmpty()) {
            document.setSettingTags(tags);
            taggedCounter.inc();
            log.debug("文档命中打标方案, articleId={}, tags={}", record.getArticleId(), tags);
        }
        out.collect(record);
    }

    @Override
    public void processBroadcastElement(MonitorSettingSnapshot snapshot, Context ctx,
                                        Collector<IngestRecord> out) throws Exception {
        if (snapshot == null || snapshot.getId() == null) {
            return;
        }
        BroadcastState<Long, SettingTagRule> rules = ctx.getBroadcastState(RULES);
        SettingTagRule rule;
        try {
            rule = SettingTagRule.compile(snapshot);
        } catch (RuntimeException e) {
            log.warn("打标规则编译失败, settingId={}, error={}", snapshot.getId(), e.getMessage());
            rule = null;
        }
        if (rule == null) {
            rules.remove(snapshot.getId());
            log.info("移除打标规则, settingId={}, queryMode={}, status={}",
                    snapshot.getId(), snapshot.getQueryMode(), snapshot.getStatus());
        } else {
            rules.put(snapshot.getId(), rule);
            log.info("更新打标规则, settingId={}, name={}", snapshot.getId(), snapshot.getName());
        }
    }

    private static String taggingText(ArticleIndexDocument document) {
        StringBuilder builder = new StringBuilder();
        append(builder, document.getTitle());
        append(builder, document.getText());
        append(builder, document.getOcr());
        append(builder, document.getAsr());
        return builder.toString();
    }

    private static void append(StringBuilder builder, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (!builder.isEmpty()) {
            builder.append('\n');
        }
        builder.append(value);
    }
}
