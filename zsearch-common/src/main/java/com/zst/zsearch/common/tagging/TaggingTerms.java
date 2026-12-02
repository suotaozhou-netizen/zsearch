package com.zst.zsearch.common.tagging;

import com.zst.zsearch.common.search.SearchExpressionParser;
import com.zst.zsearch.common.text.TextNormalizer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 打标方案关键词：从解析后的表达式中抽取纯 "|" 词表（允许括号分组的或表达式）。
 * 含 + * 的表达式无法用 Aho-Corasick 表达，需改用 percolator。
 */
public final class TaggingTerms {

    private TaggingTerms() {
    }

    public static List<String> parse(String expression) {
        if (expression == null || expression.isBlank()) {
            return List.of();
        }
        SearchExpressionParser.Node node;
        try {
            node = SearchExpressionParser.parse(expression.trim());
        } catch (SearchExpressionParser.ParseException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }

        Set<String> terms = new LinkedHashSet<>();
        collectTerms(node, terms);
        if (terms.size() > SearchExpressionParser.MAX_TERMS) {
            throw new IllegalArgumentException("打标关键词最多 " + SearchExpressionParser.MAX_TERMS + " 个");
        }
        return new ArrayList<>(terms);
    }

    private static void collectTerms(SearchExpressionParser.Node node, Set<String> terms) {
        if (node instanceof SearchExpressionParser.Term term) {
            terms.add(TextNormalizer.toSimplified(term.value()).toLowerCase(Locale.ROOT));
        } else if (node instanceof SearchExpressionParser.Or or) {
            collectTerms(or.left(), terms);
            collectTerms(or.right(), terms);
        } else {
            throw new IllegalArgumentException("打标方案关键词仅支持 | 分隔的纯词列表（不支持 + 和 *）");
        }
    }
}
