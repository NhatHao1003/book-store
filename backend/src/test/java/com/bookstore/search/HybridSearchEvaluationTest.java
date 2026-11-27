package com.bookstore.search;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Recorded synthetic rankings test fusion math; these are not measured Gemini quality or latency. */
class HybridSearchEvaluationTest {
    final HybridRanker ranker = new HybridRanker();

    @Test void evaluatesThirtyReproducibleScenariosWithoutCallingAi() throws Exception {
        JsonNode fixture;
        try (var input = getClass().getResourceAsStream("/search/hybrid-queries.json")) {
            assertNotNull(input);
            fixture = new ObjectMapper().readTree(input);
        }
        assertEquals(30, fixture.path("queries").size());
        var catalog = new HashSet<Integer>();
        fixture.path("books").forEach(book -> assertTrue(catalog.add(book.path("id").asInt())));
        for (String split : List.of("calibration", "holdout")) {
            int count = 0;
            double keywordRecall = 0, semanticRecall = 0, hybridRecall = 0;
            double keywordNdcg = 0, semanticNdcg = 0, hybridNdcg = 0;
            for (var query : fixture.path("queries")) {
                if (!split.equals(query.path("split").asText())) continue;
                count++;
                var keyword = ids(query.path("keyword"));
                var semantic = ids(query.path("semantic"));
                var exact = new HashSet<>(ids(query.path("exact")));
                var grades = new HashMap<Integer, Integer>();
                query.path("grades").fields().forEachRemaining(entry -> {
                    int id = Integer.parseInt(entry.getKey()), grade = entry.getValue().asInt();
                    assertTrue(catalog.contains(id));
                    assertTrue(grade > 0 && grade <= 2);
                    grades.put(id, grade);
                });
                assertTrue(catalog.containsAll(keyword)); assertTrue(catalog.containsAll(semantic));
                var hybrid = ranker.fuse(keyword, semantic, exact, 100);
                assertEquals(hybrid.size(), new HashSet<>(hybrid).size());
                if (!exact.isEmpty()) assertTrue(exact.contains(hybrid.getFirst()), query.path("q").asText());
                if ("unrelated".equals(query.path("kind").asText())) assertTrue(hybrid.isEmpty());
                keywordRecall += recall(keyword, grades, 10);
                semanticRecall += recall(semantic, grades, 10);
                hybridRecall += recall(hybrid, grades, 10);
                keywordNdcg += ndcg(keyword, grades, 10);
                semanticNdcg += ndcg(semantic, grades, 10);
                hybridNdcg += ndcg(hybrid, grades, 10);
            }
            assertEquals("calibration".equals(split) ? 20 : 10, count);
            assertTrue(hybridRecall >= keywordRecall);
            assertTrue(hybridNdcg > keywordNdcg);
            System.out.printf(Locale.ROOT,
                    "SYNTHETIC fusion regression only [%s n=%d]: Recall@10 keyword=%.3f semantic=%.3f hybrid=%.3f; NDCG@10 keyword=%.3f semantic=%.3f hybrid=%.3f%n",
                    split, count, keywordRecall/count, semanticRecall/count, hybridRecall/count,
                    keywordNdcg/count, semanticNdcg/count, hybridNdcg/count);
        }
    }

    @Test void metricCalculationsHaveKnownBoundsAndIdealOrdering() {
        var grades = Map.of(1, 2, 2, 1);
        assertEquals(0.5, recall(List.of(1), grades, 1));
        assertEquals(1, ndcg(List.of(1, 2), grades, 10), 1e-10);
        assertTrue(ndcg(List.of(2, 1), grades, 10) < 1);
        assertEquals(0, ndcg(List.of(9), grades, 10));
        assertEquals(1, recall(List.of(), Map.of(), 10));
    }

    private static List<Integer> ids(JsonNode array) {
        var result = new ArrayList<Integer>(); array.forEach(node -> result.add(node.asInt())); return result;
    }
    private static double recall(List<Integer> ranked, Map<Integer, Integer> grades, int limit) {
        if (grades.isEmpty()) return ranked.isEmpty() ? 1 : 0;
        return ranked.stream().limit(limit).distinct().filter(grades::containsKey).count() / (double) grades.size();
    }
    private static double ndcg(List<Integer> ranked, Map<Integer, Integer> grades, int limit) {
        var ideal = grades.values().stream().sorted(Comparator.reverseOrder()).limit(limit).toList();
        double actual = 0, maximum = 0;
        for (int i = 0; i < ideal.size(); i++) maximum += (Math.pow(2, ideal.get(i)) - 1) / log2(i + 2);
        for (int i = 0; i < Math.min(limit, ranked.size()); i++)
            actual += (Math.pow(2, grades.getOrDefault(ranked.get(i), 0)) - 1) / log2(i + 2);
        return maximum == 0 ? 0 : actual / maximum;
    }
    private static double log2(double number) { return Math.log(number) / Math.log(2); }
}
