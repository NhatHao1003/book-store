package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;

import java.text.Normalizer;
import java.util.*;

/** Reciprocal Rank Fusion: combine rankings without comparing unlike scores. */
public final class HybridSearchRanker {
    private HybridSearchRanker() {
    }

    public static List<BookResponse> rank(String query, List<BookResponse> books,
                                          Map<Integer, float[]> vectors, float[] queryVector, double threshold) {
        String term = normalize(query);
        var keywords = books.stream()
                .filter(book -> normalize(book.title()).contains(term)
                        || normalize(book.author()).contains(term) || normalize(book.publisher()).contains(term))
                .sorted(Comparator.comparing((BookResponse book) -> !normalize(book.title()).equals(term))
                        .thenComparing(BookResponse::id))
                .toList();
        var similarities = new HashMap<Integer, Double>();
        for (var book : books) {
            float[] vector = vectors.get(book.id());
            if (vector != null) {
                double similarity = cosine(queryVector, vector);
                if (similarity >= threshold)
                    similarities.put(book.id(), similarity);
            }
        }
        var semantic = books.stream().filter(book -> similarities.containsKey(book.id()))
                .sorted(Comparator.comparingDouble((BookResponse book) -> similarities.get(book.id())).reversed()
                        .thenComparing(BookResponse::id))
                .toList();
        var scores = new HashMap<Integer, Double>();
        addRanks(scores, keywords);
        addRanks(scores, semantic);

        return books.stream().filter(book -> scores.containsKey(book.id()))
                .sorted(Comparator.comparing((BookResponse book) -> !normalize(book.title()).equals(term))
                        .thenComparing(Comparator.comparingDouble((BookResponse book) -> scores.get(book.id())).reversed())
                        .thenComparing(BookResponse::id))
                .toList();
    }

    private static void addRanks(Map<Integer, Double> scores, List<BookResponse> books) {
        for (int i = 0; i < books.size(); i++)
            scores.merge(books.get(i).id(), 1.0 / (60 + i + 1), Double::sum);
    }

    public static double cosine(float[] first, float[] second) {
        if (first == null || second == null || first.length != second.length)
            throw new IllegalArgumentException("Embedding dimensions do not match");
        double dot = 0;
        double firstNorm = 0;
        double secondNorm = 0;
        for (int i = 0; i < first.length; i++) {
            dot += (double) first[i] * second[i];
            firstNorm += (double) first[i] * first[i];
            secondNorm += (double) second[i] * second[i];
        }
        return firstNorm == 0 || secondNorm == 0 ? 0 : dot / Math.sqrt(firstNorm * secondNorm);
    }

    public static String normalize(String value) {
        return Normalizer.normalize(Objects.toString(value, ""), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('đ', 'd')
                .strip().replaceAll("\\s+", " ");
    }
}
