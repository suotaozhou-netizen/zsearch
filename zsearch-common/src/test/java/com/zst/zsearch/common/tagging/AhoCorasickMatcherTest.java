package com.zst.zsearch.common.tagging;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AhoCorasickMatcherTest {

    @Test
    void matchesAnyTermAcrossOverlaps() {
        AhoCorasickMatcher matcher = AhoCorasickMatcher.build(List.of("园山街道", "龙岗园山", "lol"));
        assertThat(matcher.matches("今天龙岗园山街道发生拥堵")).isTrue();
        assertThat(matcher.matches("周末去园山街道办事")).isTrue();
        assertThat(matcher.matches("Play LOL all day")).isTrue();
        assertThat(matcher.matches("与此无关的内容")).isFalse();
    }

    @Test
    void handlesFailLinksForSharedSuffix() {
        AhoCorasickMatcher matcher = AhoCorasickMatcher.build(List.of("ab", "bc", "abc"));
        assertThat(matcher.matches("xxabcxx")).isTrue();
        assertThat(matcher.matches("xxbcxx")).isTrue();
        assertThat(matcher.matches("xxaxx")).isFalse();
    }
}
