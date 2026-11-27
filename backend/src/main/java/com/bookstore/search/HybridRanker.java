package com.bookstore.search;

import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class HybridRanker {
    public List<Integer> fuse(List<Integer> keyword, List<Integer> semantic, Set<Integer> exact, int limit) {
        var keywordRanks = ranks(keyword);
        var semanticRanks = ranks(semantic);
        var ids = new HashSet<>(keywordRanks.keySet());
        ids.addAll(semanticRanks.keySet());
        return ids.stream().sorted(Comparator.<Integer, Boolean>comparing(exact::contains).reversed()
                .thenComparing(Comparator.<Integer>comparingDouble(id -> score(keywordRanks, id) + score(semanticRanks, id)).reversed())
                .thenComparingInt(id -> keywordRanks.getOrDefault(id, Integer.MAX_VALUE))
                .thenComparingInt(id -> semanticRanks.getOrDefault(id, Integer.MAX_VALUE))
                .thenComparingInt(Integer::intValue)).limit(limit).toList();
    }

    private Map<Integer, Integer> ranks(List<Integer> ids) {
        var ranks = new LinkedHashMap<Integer, Integer>();
        for (Integer id : ids) ranks.putIfAbsent(id, ranks.size() + 1);
        return ranks;
    }

    private double score(Map<Integer, Integer> ranks, Integer id) {
        return ranks.containsKey(id) ? 1.0 / (60 + ranks.get(id)) : 0;
    }
}
