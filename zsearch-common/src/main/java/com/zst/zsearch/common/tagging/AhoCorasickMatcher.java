package com.zst.zsearch.common.tagging;

import java.io.Serializable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 只关心“是否命中任意词”的 Aho-Corasick 实现，可直接作为 Flink 广播态对象。
 */
public final class AhoCorasickMatcher implements Serializable {

    private static final long serialVersionUID = 1L;

    private final List<Map<Character, Integer>> transitions;
    private final int[] fail;
    private final boolean[] matched;

    private AhoCorasickMatcher(List<Map<Character, Integer>> transitions, int[] fail, boolean[] matched) {
        this.transitions = transitions;
        this.fail = fail;
        this.matched = matched;
    }

    public static AhoCorasickMatcher build(Collection<String> terms) {
        List<String> normalized = terms.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(term -> !term.isEmpty())
                .map(term -> term.toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Aho-Corasick 词表不能为空");
        }

        List<Map<Character, Integer>> transitions = new ArrayList<>();
        List<Boolean> terminal = new ArrayList<>();
        transitions.add(new HashMap<>());
        terminal.add(false);

        for (String term : normalized) {
            int node = 0;
            for (int i = 0; i < term.length(); i++) {
                char c = term.charAt(i);
                Map<Character, Integer> edges = transitions.get(node);
                Integer child = edges.get(c);
                if (child == null) {
                    child = transitions.size();
                    edges.put(c, child);
                    transitions.add(new HashMap<>());
                    terminal.add(false);
                }
                node = child;
            }
            terminal.set(node, true);
        }

        int size = transitions.size();
        int[] fail = new int[size];
        boolean[] matched = new boolean[size];
        for (int i = 0; i < size; i++) {
            matched[i] = terminal.get(i);
        }

        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int child : transitions.get(0).values()) {
            queue.add(child);
        }
        while (!queue.isEmpty()) {
            int node = queue.poll();
            if (matched[fail[node]]) {
                matched[node] = true;
            }
            for (Map.Entry<Character, Integer> edge : transitions.get(node).entrySet()) {
                char c = edge.getKey();
                int child = edge.getValue();
                int f = fail[node];
                while (f != 0 && !transitions.get(f).containsKey(c)) {
                    f = fail[f];
                }
                Integer target = transitions.get(f).get(c);
                fail[child] = target != null && target != child ? target : 0;
                queue.add(child);
            }
        }
        return new AhoCorasickMatcher(transitions, fail, matched);
    }

    public boolean matches(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        int node = 0;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            while (node != 0 && !transitions.get(node).containsKey(c)) {
                node = fail[node];
            }
            node = transitions.get(node).getOrDefault(c, 0);
            if (matched[node]) {
                return true;
            }
        }
        return false;
    }
}
