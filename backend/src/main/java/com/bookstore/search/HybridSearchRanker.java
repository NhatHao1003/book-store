package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;

import java.text.Normalizer;
import java.util.*;

/** Reciprocal Rank Fusion: combine rankings without comparing unlike scores. */
public final class HybridSearchRanker {
    private HybridSearchRanker() {
    }

    public static List<BookResponse> rank(String query, List<BookResponse> books,
                                          Map<Integer, Double> similarities) {
        String term = normalize(query);
        var keywords = books.stream()
                .filter(book -> normalize(book.title()).contains(term)
                        || normalize(book.author()).contains(term) || normalize(book.publisher()).contains(term))
                .sorted(Comparator.comparing((BookResponse book) -> !normalize(book.title()).equals(term))
                        .thenComparing(BookResponse::id))
                .toList();
        // Cosine đã được MariaDB tính; Java chỉ gộp hai bảng thứ hạng bằng RRF.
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
        for (int i = 0; i < books.size(); i++) {
            scores.merge(books.get(i).id(), 1.0 / (60 + i + 1), Double::sum);
        }
    }

    public static String normalize(String value) {
        return Normalizer.normalize(Objects.toString(value, ""), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('đ', 'd')
                .strip().replaceAll("\\s+", " ");
    }
}
