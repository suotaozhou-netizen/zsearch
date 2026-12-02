package com.zst.zsearch.common.text;

import com.hankcs.hanlp.HanLP;

import java.text.Normalizer;
import java.util.Locale;

/**
 * 入库过滤和查询过滤共用的文本归一化：NFKC、去零宽/控制字符、压缩空白、繁转简、ASCII 小写。
 */
public final class TextNormalizer {

    private TextNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC);
        StringBuilder builder = new StringBuilder(normalized.length());
        boolean pendingSpace = false;
        for (int index = 0; index < normalized.length(); ) {
            int codePoint = normalized.codePointAt(index);
            index += Character.charCount(codePoint);
            if (isInvisible(codePoint)) {
                continue;
            }
            if (Character.isWhitespace(codePoint)) {
                pendingSpace = builder.length() > 0;
                continue;
            }
            if (pendingSpace) {
                builder.append(' ');
                pendingSpace = false;
            }
            builder.appendCodePoint(codePoint);
        }
        return toSimplified(builder.toString()).toLowerCase(Locale.ROOT);
    }

    /**
     * 只做繁转简，保留原始大小写、空白和标点，供写入侧保持展示内容不变。
     */
    public static String toSimplified(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return HanLP.convertToSimplifiedChinese(value);
    }

    private static boolean isInvisible(int codePoint) {
        if (codePoint == 0xFEFF
                || (codePoint >= 0x200B && codePoint <= 0x200F)
                || (codePoint >= 0x202A && codePoint <= 0x202E)
                || (codePoint >= 0x2060 && codePoint <= 0x2064)) {
            return true;
        }
        int type = Character.getType(codePoint);
        return type == Character.CONTROL || type == Character.FORMAT;
    }
}
