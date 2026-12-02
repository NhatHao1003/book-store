package com.bookstore.service;

import com.bookstore.entity.Book;
import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.BookSpecification;
import com.bookstore.repository.FeaturedBookSpecification;
import com.bookstore.dto.SearchDtos.*;
import com.bookstore.search.HybridRanker;
import com.bookstore.repository.KeywordCandidateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class SearchService {
    private static final int CANDIDATE_LIMIT = 100;
    private static final Logger log = LoggerFactory.getLogger(SearchService.class);
    private final BookRepository books;
    private final CatalogMapper mapper;
    private final SemanticSearchService semantic;
    private final KeywordCandidateRepository keywords;
    private final HybridRanker ranker;
    private final TransactionTemplate read;

    public SearchService(BookRepository books, CatalogMapper mapper, SemanticSearchService semantic,
                         KeywordCandidateRepository keywords, HybridRanker ranker, PlatformTransactionManager transactions) {
        this.books = books;
        this.mapper = mapper;
        this.semantic = semantic;
        this.keywords = keywords;
        this.ranker = ranker;
        this.read = new TransactionTemplate(transactions);
        this.read.setReadOnly(true);
    }

    public CatalogResponse search(SearchRequest request) {
        request.filters().validate();
        if (request.getQ().length() > 500) {
            throw new BusinessException(400, "INVALID_QUERY", "Truy vấn tối đa 500 ký tự.");
        }
        if (request.getPage() < 0 || request.getSize() < 1 || request.getSize() > 48) {
            throw new BusinessException(400, "INVALID_PAGE", "Phân trang không hợp lệ.");
        }
        boolean browse = request.getQ().isBlank();
        String effectiveSort = request.getSort();
        if (effectiveSort == null || effectiveSort.isBlank()) effectiveSort = browse ? "newest" : "relevance";
        if (!browse && "featured".equals(effectiveSort)) effectiveSort = "relevance";
        Sort sort = switch (effectiveSort) {
            case "price_asc" -> Sort.by("price").ascending().and(Sort.by("id"));
            case "price_desc" -> Sort.by("price").descending().and(Sort.by("id"));
            case "title_asc" -> Sort.by("title").and(Sort.by("id"));
            case "featured", "relevance" -> Sort.unsorted();
            case "newest" -> Sort.by("id").descending();
            default -> throw new BusinessException(400, "INVALID_SORT", "Thứ tự sắp xếp không hợp lệ.");
        };
        String finalSort = effectiveSort;
        if (browse) return read.execute(tx -> browse(request, finalSort, sort));

        long started = System.nanoTime();
        var keyword = keywords.search(request.getQ(), request.filters(), CANDIDATE_LIMIT + 1);
        long keywordDone = System.nanoTime();
        var meaning = semantic.candidates(request.getQ(), request.filters(), CANDIDATE_LIMIT + 1);
        long semanticDone = System.nanoTime();
        var keywordIds = keyword.ids().stream().distinct().limit(CANDIDATE_LIMIT).toList();
        var semanticIds = meaning.ids().stream().distinct().limit(CANDIDATE_LIMIT).toList();
        var union = new HashSet<>(keywordIds);
        union.addAll(semanticIds);
        boolean truncated = keyword.ids().size() > CANDIDATE_LIMIT || meaning.ids().size() > CANDIDATE_LIMIT
                || union.size() > CANDIDATE_LIMIT;
        var ids = ranker.fuse(keywordIds, semanticIds, keyword.exactTitleIds(), CANDIDATE_LIMIT);
        boolean ready = "READY".equals(meaning.status());
        var metadata = new SearchMetadata(ready ? "READY" : "DEGRADED",
                ready ? "Những cuốn sách phù hợp nhất với nội dung bạn tìm."
                        : "Tìm theo nhu cầu tạm thời không khả dụng; đang hiển thị kết quả từ khóa.",
                effectiveSort, "CANDIDATE_WINDOW", CANDIDATE_LIMIT, truncated);
        long fused = System.nanoTime();
        var result = read.execute(tx -> materialize(request, ids, finalSort, sort, metadata));
        log.info("Hybrid search keywordMs={} semanticMs={} fusionMs={} catalogMs={} keywordCount={} semanticCount={} status={} truncated={}",
                (keywordDone-started)/1_000_000, (semanticDone-keywordDone)/1_000_000,
                (fused-semanticDone)/1_000_000, (System.nanoTime()-fused)/1_000_000,
                keywordIds.size(), semanticIds.size(), meaning.status(), truncated);
        return result;
    }

    private CatalogResponse browse(SearchRequest request, String effectiveSort, Sort sort) {
        var specification = BookSpecification.filtered(request.filters(), null);
        if ("featured".equals(effectiveSort)) {
            var now = LocalDateTime.now();
            specification = specification.and(FeaturedBookSpecification.ranked(now.minus(Duration.ofDays(30)), now));
        } else if ("relevance".equals(effectiveSort)) {
            sort = Sort.by("id").descending();
        }
        var result = books.findAll(specification, PageRequest.of(request.getPage(), request.getSize(), sort));
        return new CatalogResponse(result.map(mapper::book).getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(),
                new SearchMetadata("EMPTY_QUERY", "Danh mục sách.", effectiveSort, "EXACT", null, false));
    }

    private CatalogResponse materialize(SearchRequest request, List<Long> ids, String effectiveSort,
                                        Sort sort, SearchMetadata metadata) {
        List<Book> current = ids.isEmpty() ? List.of() : books.findAll(
                BookSpecification.filtered(request.filters(), null)
                        .and((root, query, cb) -> root.get("id").in(ids)), sort);
        if ("relevance".equals(effectiveSort) && current.size() > 1) {
            var positions = new HashMap<Long, Integer>();
            for (int i = 0; i < ids.size(); i++) positions.put(ids.get(i), i);
            current.sort(Comparator.comparingInt(book -> positions.get(book.getId())));
        }
        int total = current.size();
        int from = (int) Math.min((long) request.getPage() * request.getSize(), total);
        int to = Math.min(from + request.getSize(), total);
        return new CatalogResponse(current.subList(from, to).stream().map(mapper::book).toList(),
                request.getPage(), request.getSize(), total, (total + request.getSize() - 1) / request.getSize(), metadata);
    }
}
