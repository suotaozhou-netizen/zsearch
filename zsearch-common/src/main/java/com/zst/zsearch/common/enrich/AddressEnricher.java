package com.zst.zsearch.common.enrich;

import com.hankcs.hanlp.HanLP;
import com.hankcs.hanlp.seg.Segment;
import com.hankcs.hanlp.seg.common.Term;
import com.zst.zsearch.common.model.ArticleIndexDocument;
import com.zst.zsearch.common.model.RawArticle;
import com.zst.zsearch.common.text.TextNormalizer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 基于 HanLP 地名识别（ns）提取涉及地。
 * 相邻地名会合并为完整地址，同时保留各行政区片段，便于按市/区精确过滤。
 */
public class AddressEnricher implements ArticleEnricher {

    private static final int MAX_SCAN_LENGTH = 2000;
    private static final int MAX_ADDRESS_COUNT = 20;
    private static final int MAX_ADDRESS_LENGTH = 128;

    private static final Set<String> STOP_WORDS = Set.of(
            "中国", "全国", "我国", "国内", "国外", "境内", "境外",
            "当地", "本地", "地区", "这里", "那里", "各地", "全球", "世界");

    private final ThreadLocal<Segment> segment = ThreadLocal.withInitial(() ->
            HanLP.newSegment().enablePlaceRecognize(true).enableOffset(true));

    @Override
    public void enrich(RawArticle source, ArticleIndexDocument target) {
        Set<String> addresses = new LinkedHashSet<>();
        addAll(addresses, target.getAddress(), false);
        addAll(addresses, extract(source.getTitle()));
        addAll(addresses, extract(source.getText()));
        addAll(addresses, extract(source.getOcr()));
        addAll(addresses, extract(source.getAsr()));
        target.setAddress(limit(addresses));
    }

    private List<String> extract(String text) {
        if (!TextSupport.hasText(text)) {
            return List.of();
        }
        String simplified = TextNormalizer.toSimplified(text);
        String clipped = simplified.length() > MAX_SCAN_LENGTH
                ? simplified.substring(0, MAX_SCAN_LENGTH)
                : simplified;
        List<Term> terms = segment.get().seg(clipped);

        List<String> result = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder merged = new StringBuilder();
        int expectedOffset = -1;

        for (Term term : terms) {
            if (!isPlace(term)) {
                flush(result, current, merged);
                continue;
            }
            if (!current.isEmpty() && term.offset == expectedOffset) {
                current.add(term.word);
                merged.append(term.word);
            } else {
                flush(result, current, merged);
                current.add(term.word);
                merged.append(term.word);
            }
            expectedOffset = term.offset + term.word.length();
        }
        flush(result, current, merged);
        return result;
    }

    private boolean isPlace(Term term) {
        return term.nature != null
                && term.nature.toString().startsWith("ns")
                && !STOP_WORDS.contains(term.word);
    }

    private void flush(List<String> result, List<String> current, StringBuilder merged) {
        if (current.isEmpty()) {
            return;
        }
        result.add(merged.toString());
        result.addAll(current);
        current.clear();
        merged.setLength(0);
    }

    private void addAll(Set<String> addresses, List<String> values) {
        addAll(addresses, values, true);
    }

    private void addAll(Set<String> addresses, List<String> values, boolean filterStopWords) {
        if (values == null) {
            return;
        }
        for (String value : values) {
            if (value == null) {
                continue;
            }
            String trimmed = TextNormalizer.toSimplified(value.trim());
            if (trimmed.length() < 2) {
                continue;
            }
            if (filterStopWords && STOP_WORDS.contains(trimmed)) {
                continue;
            }
            if (trimmed.length() > MAX_ADDRESS_LENGTH) {
                trimmed = trimmed.substring(0, MAX_ADDRESS_LENGTH);
            }
            addresses.add(trimmed);
            if (addresses.size() >= MAX_ADDRESS_COUNT) {
                return;
            }
        }
    }

    private List<String> limit(Set<String> addresses) {
        return addresses.stream().limit(MAX_ADDRESS_COUNT).toList();
    }
}
