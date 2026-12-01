package com.bookstore.recommendation;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.entity.Book;
import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.BookSpecification;
import com.bookstore.repository.CategoryRepository;
import com.bookstore.search.SearchDtos.BookFilters;
import com.bookstore.tracking.ActivityEventRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.bookstore.recommendation.RecommendationDtos.*;

@Service
public class RecommendationService {
    private final BookRepository books;
    private final CategoryRepository categories;
    private final ActivityEventRepository events;
    private final CatalogMapper mapper;
    private final boolean trackingEnabled;

    public RecommendationService(BookRepository books, CategoryRepository categories,
                                 ActivityEventRepository events, CatalogMapper mapper,
                                 @Value("${app.tracking.enabled:false}") boolean trackingEnabled) {
        this.books = books;
        this.categories = categories;
        this.events = events;
        this.mapper = mapper;
        this.trackingEnabled = trackingEnabled;
    }

    @Transactional(readOnly = true)
    public RecommendationResponse recommend(Long accountId, List<Integer> preferredCategoryIds) {
        List<Integer> preferences = normalizePreferences(preferredCategoryIds);
        Map<Integer, Integer> categoryWeights = new HashMap<>();
        Map<Integer, Integer> authorWeights = new HashMap<>();
        Set<Integer> sourceIds = new HashSet<>();

        if (trackingEnabled && accountId != null) {
            Instant end = Instant.now();
            for (var interest : events.recentBookInterests(accountId, end.minus(Duration.ofDays(30)), end)) {
                sourceIds.add(interest.getBookId());
                if (interest.getCategoryId() != null) {
                    categoryWeights.merge(interest.getCategoryId(), interest.getWeight(), Integer::sum);
                }
                if (interest.getAuthorId() != null) {
                    authorWeights.merge(interest.getAuthorId(), interest.getWeight(), Integer::sum);
                }
            }
        }

        // Score the active, in-stock catalog in memory; revisit candidate queries if the catalog grows substantially.
        List<Book> candidates = books.findAll(
                BookSpecification.filtered(new BookFilters(null, null, null, true), ""),
                Sort.by(Sort.Direction.ASC, "id"));
        List<ScoredBook> ranked = candidates.stream()
                .filter(book -> !sourceIds.contains(book.getId()))
                .map(book -> score(book, preferences, categoryWeights, authorWeights))
                .sorted(Comparator.comparingInt(ScoredBook::score).reversed()
                        .thenComparing((ScoredBook item) -> item.book().isBestseller(), Comparator.reverseOrder())
                        .thenComparing(item -> item.book().getRating(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(item -> item.book().getId()))
                .limit(5)
                .toList();

        List<RecommendedBook> items = ranked.stream()
                .map(item -> new RecommendedBook(mapper.book(item.book()), item.reason()))
                .toList();
        RecommendationMode mode = ranked.stream().anyMatch(item -> item.score() > 0)
                ? RecommendationMode.PERSONALIZED : RecommendationMode.DISCOVERY;
        return new RecommendationResponse(mode, items);
    }

    private List<Integer> normalizePreferences(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        if (ids.size() > 3 || ids.stream().anyMatch(id -> id == null || id <= 0)) invalidPreferences();
        List<Integer> normalized = ids.stream().distinct().sorted().toList();
        if (categories.findAllById(normalized).size() != normalized.size()) invalidPreferences();
        return normalized;
    }

    private ScoredBook score(Book book, List<Integer> preferences,
                             Map<Integer, Integer> categoryWeights, Map<Integer, Integer> authorWeights) {
        boolean preferred = preferences.contains(book.getCategory().getId());
        int categoryWeight = categoryWeights.getOrDefault(book.getCategory().getId(), 0);
        int authorWeight = book.getAuthor() == null ? 0 : authorWeights.getOrDefault(book.getAuthor().getId(), 0);
        int score = (preferred ? 10 : 0) + 2 * categoryWeight + authorWeight;
        String reason = preferred ? "Phù hợp với thể loại bạn yêu thích"
                : categoryWeight > 0 ? "Cùng thể loại với sách bạn đã quan tâm"
                : authorWeight > 0 ? "Cùng tác giả với sách bạn đã quan tâm"
                : "Khám phá thêm sách hay";
        return new ScoredBook(book, score, reason);
    }

    private static void invalidPreferences() {
        throw new BusinessException(400, "INVALID_PREFERENCES", "Vui lòng chọn tối đa 3 thể loại hợp lệ.");
    }

    private record ScoredBook(Book book, int score, String reason) {
    }
}
