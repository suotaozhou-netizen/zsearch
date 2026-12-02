package com.zst.zsearch.streaming.tagging;

import com.zst.zsearch.common.tagging.MonitorSettingSnapshot;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SettingTagRuleTest {

    @Test
    void compilesTagModeSnapshot() {
        MonitorSettingSnapshot snapshot = snapshot(1, "园山街道|龙岗园山", "深圳");
        SettingTagRule rule = SettingTagRule.compile(snapshot);

        assertThat(rule).isNotNull();
        assertThat(rule.getSettingId()).isEqualTo(1L);
        assertThat(rule.matches("龙岗园山街道发生拥堵")).isTrue();
        assertThat(rule.matches("深圳龙岗园山")).isFalse();
        assertThat(rule.matches("无关内容")).isFalse();
    }

    @Test
    void acceptsGroupedOrExpression() {
        MonitorSettingSnapshot snapshot = snapshot(2, "(园山街道|龙岗园山)|坪地", null);
        SettingTagRule rule = SettingTagRule.compile(snapshot);

        assertThat(rule).isNotNull();
        assertThat(rule.matches("坪地街道今日停水")).isTrue();
    }

    @Test
    void ignoresNonTagModeOrDeleted() {
        MonitorSettingSnapshot queryMode = snapshot(1, "园山街道", null);
        queryMode.setQueryMode(0);
        assertThat(SettingTagRule.compile(queryMode)).isNull();

        MonitorSettingSnapshot deleted = snapshot(1, "园山街道", null);
        deleted.setStatus(1);
        assertThat(SettingTagRule.compile(deleted)).isNull();
    }

    private static MonitorSettingSnapshot snapshot(long id, String keywords, String excludes) {
        MonitorSettingSnapshot snapshot = new MonitorSettingSnapshot();
        snapshot.setId(id);
        snapshot.setName("测试方案");
        snapshot.setQueryMode(1);
        snapshot.setStatus(0);
        snapshot.setKeywords(keywords);
        snapshot.setExcludeKeywords(excludes);
        snapshot.setMaxBackfillDays(7);
        return snapshot;
    }
}
