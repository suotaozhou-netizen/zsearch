package com.zst.zsearch.streaming.tagging;

import com.zst.zsearch.common.tagging.AhoCorasickMatcher;
import com.zst.zsearch.common.tagging.MonitorSettingSnapshot;
import com.zst.zsearch.common.tagging.TaggingTerms;

import java.io.Serializable;
import java.util.List;

/**
 * 编译后的打标规则：命中任一关键词且不命中排除词时打上 settingId 标签。
 */
public final class SettingTagRule implements Serializable {

    private static final long serialVersionUID = 1L;

    private final long settingId;
    private final AhoCorasickMatcher include;
    private final AhoCorasickMatcher exclude;

    public SettingTagRule(long settingId, AhoCorasickMatcher include, AhoCorasickMatcher exclude) {
        this.settingId = settingId;
        this.include = include;
        this.exclude = exclude;
    }

    public static SettingTagRule compile(MonitorSettingSnapshot snapshot) {
        if (snapshot == null || snapshot.getId() == null
                || !Integer.valueOf(1).equals(snapshot.getQueryMode())
                || !Integer.valueOf(0).equals(snapshot.getStatus())) {
            return null;
        }
        List<String> terms = TaggingTerms.parse(snapshot.getKeywords());
        if (terms.isEmpty()) {
            return null;
        }
        List<String> excludes = TaggingTerms.parse(snapshot.getExcludeKeywords());
        AhoCorasickMatcher excludeMatcher = excludes.isEmpty()
                ? null
                : AhoCorasickMatcher.build(excludes);
        return new SettingTagRule(snapshot.getId(),
                AhoCorasickMatcher.build(terms), excludeMatcher);
    }

    public long getSettingId() {
        return settingId;
    }

    public boolean matches(String text) {
        if (!include.matches(text)) {
            return false;
        }
        return exclude == null || !exclude.matches(text);
    }
}
