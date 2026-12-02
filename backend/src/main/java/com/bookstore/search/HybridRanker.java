package com.bookstore.search;

import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class HybridRanker {
    public List<Long> fuse(List<Long> keyword, List<Long> semantic, Set<Long> exact, int limit) {
        var keywordRanks = ranks(keyword);
        var semanticRanks = ranks(semantic);
        var ids = new HashSet<>(keywordRanks.keySet());
        ids.addAll(semanticRanks.keySet());
        return ids.stream().sorted(Comparator.<Long, Boolean>comparing(exact::contains).reversed()
                .thenComparing(Comparator.<Long>comparingDouble(id -> score(keywordRanks, id) + score(semanticRanks, id)).reversed())
                .thenComparingInt(id -> keywordRanks.getOrDefault(id, Integer.MAX_VALUE))
                .thenComparingInt(id -> semanticRanks.getOrDefault(id, Integer.MAX_VALUE))
                .thenComparingLong(Long::longValue)).limit(limit).toList();
    }

    private Map<Long, Integer> ranks(List<Long> ids) {
        var ranks = new LinkedHashMap<Long, Integer>();
        for (Long id : ids) ranks.putIfAbsent(id, ranks.size() + 1);
        return ranks;
    }

    private double score(Map<Long, Integer> ranks, Long id) {
        return ranks.containsKey(id) ? 1.0 / (60 + ranks.get(id)) : 0;
    }
}
