package com.zst.zsearch.common.search;

import com.zst.zsearch.common.text.TextNormalizer;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 单字关键词准入策略：拒绝无检索意义的虚词单字和非字母数字单字。
 * 停用字集合由服务端启动时从数据库加载，未加载成功时使用内置默认值。
 */
public final class KeywordSingleCharPolicy {

    private static final Set<String> DEFAULT_STOP_CHARS = Set.of(
            "的", "地", "得", "了", "着", "过", "吗", "呢", "吧", "啊", "呀", "嘛", "哦", "呗", "么",
            "在", "和", "与", "及", "或", "而", "且", "则", "因", "由", "于", "以", "为", "对",
            "向", "从", "到", "给", "被", "把", "让", "使",
            "我", "你", "他", "她", "它", "们", "这", "那", "其", "此", "谁", "啥", "哪", "什", "怎",
            "是", "有", "也", "都", "就", "又", "还", "才", "只", "很", "太", "更", "最", "不",
            "没", "无", "非", "未", "已", "将", "正", "再", "却", "但",
            "个", "些", "种", "次", "件", "条",
            "之", "乎", "者", "矣", "焉", "哉"
    );

    private static volatile Set<String> stopChars = DEFAULT_STOP_CHARS;

    private KeywordSingleCharPolicy() {
    }

    public static void updateStopChars(Collection<String> values) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        if (values != null) {
            for (String value : values) {
                String candidate = TextNormalizer.normalize(value);
                if (candidate != null && !candidate.isBlank()
                        && candidate.codePointCount(0, candidate.length()) == 1) {
                    normalized.add(candidate);
                }
            }
        }
        stopChars = normalized.isEmpty() ? DEFAULT_STOP_CHARS : Set.copyOf(normalized);
    }

    public static void resetToDefault() {
        stopChars = DEFAULT_STOP_CHARS;
    }

    public static void validate(SearchExpressionParser.Node node) {
        Violation violation = findViolation(node);
        if (violation != null) {
            throw new IllegalArgumentException(violation.message());
        }
    }

    public static Violation findViolation(SearchExpressionParser.Node node) {
        if (node == null) {
            return null;
        }
        if (node instanceof SearchExpressionParser.Term term) {
            return checkTerm(term);
        }
        if (node instanceof SearchExpressionParser.And and) {
            Violation left = findViolation(and.left());
            return left != null ? left : findViolation(and.right());
        }
        if (node instanceof SearchExpressionParser.Or or) {
            Violation left = findViolation(or.left());
            return left != null ? left : findViolation(or.right());
        }
        if (node instanceof SearchExpressionParser.Near near) {
            for (SearchExpressionParser.Term term : near.terms()) {
                Violation violation = checkTerm(term);
                if (violation != null) {
                    return violation;
                }
            }
        }
        return null;
    }

    private static Violation checkTerm(SearchExpressionParser.Term term) {
        String value = TextNormalizer.normalize(term.value());
        if (value == null || value.isBlank()) {
            return new Violation(term.value(), "关键词不能为空");
        }
        if (value.codePointCount(0, value.length()) != 1) {
            return null;
        }
        int codePoint = value.codePointAt(0);
        if (!Character.isLetterOrDigit(codePoint)) {
            return new Violation(value, "单字“" + value + "”不是有效检索字符");
        }
        if (stopChars.contains(value)) {
            return new Violation(value, "单字“" + value + "”无检索意义，请输入至少 2 个字");
        }
        return null;
    }

    public record Violation(String charValue, String message) {
    }
}
