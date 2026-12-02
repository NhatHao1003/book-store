package com.bookstore.service;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.BookSpecification;
import com.bookstore.dto.SearchDtos.*;
import com.bookstore.search.SearchConfiguration;
import com.bookstore.search.SearchIndexService;
import com.bookstore.repository.VectorCandidateRepository;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@Service
public class SemanticSearchService {
    private final VectorStore store;
    private final SearchIndexService index;
    private final BookRepository books;
    private final CatalogMapper mapper;
    private final SearchConfiguration.Properties properties;
    private final TransactionTemplate read;
    private final EmbeddingModel model;
    private final VectorCandidateRepository vectors;

    public SemanticSearchService(ObjectProvider<VectorStore> stores, SearchIndexService index,
                                 BookRepository books, CatalogMapper mapper,
                                 SearchConfiguration.Properties properties, PlatformTransactionManager transactions,
                                 ObjectProvider<EmbeddingModel> models,
                                 VectorCandidateRepository vectors) {
        this.store = stores.getIfAvailable();
        this.model = models.getIfAvailable();
        this.vectors = vectors;
        this.index = index;
        this.books = books;
        this.mapper = mapper;
        this.properties = properties;
        this.read = new TransactionTemplate(transactions);
        this.read.setReadOnly(true);
    }

    public record CandidateResult(List<Long> ids, String status) { }

    public CandidateResult candidates(String q, BookFilters filters, int limit) {
        String trimmed = q == null ? "" : q.trim();
        if (trimmed.isEmpty() || trimmed.length() > 500 || filters == null || limit < 1 || limit > 101) {
            throw new BusinessException(400, "INVALID_QUERY", "Invalid semantic candidate query");
        }
        filters.validate();
        if (!properties.enabled() || model == null) return new CandidateResult(List.of(), "DISABLED");
        try {
            if (index.countVectors() == 0) return new CandidateResult(List.of(), "NO_INDEX");
            // Embedding HTTP completes before the short JDBC query acquires its connection.
            var embedding = model.embed(trimmed);
            return new CandidateResult(vectors.find(embedding, filters, properties.minSimilarity(), limit), "READY");
        } catch (RuntimeException failure) {
            return new CandidateResult(List.of(), "UNAVAILABLE");
        }
    }

    public SemanticResponse search(SemanticQuery query) {
        if (!properties.enabled() || store == null) {
            throw unavailable("DISABLED", "Tìm theo nhu cầu chưa được bật hoặc thiếu API key.");
        }
        // Chỉ lời gọi vector/API nằm trong catch; lỗi catalog không bị đổi thành lỗi AI.
        List<Document> documents;
        try {
            int count=index.countVectors();
            if(count==0) return response(List.of(),query.limit());
            documents = store.similaritySearch(org.springframework.ai.vectorstore.SearchRequest.builder()
                    .query(query.q())
                    .topK(count)
                    .similarityThreshold(properties.minSimilarity())
                    .build());
        } catch (RuntimeException e) {
            throw unavailable("UNAVAILABLE", "Tìm theo nhu cầu tạm gián đoạn. Bạn có thể chọn tìm thông thường.");
        }

        var scores = new HashMap<Long, Double>();
        for (var document : documents) {
            Object id = document.getMetadata().get("bookId");
            Double score = document.getScore();
            if (id instanceof Number number && score != null && Double.isFinite(score)
                    && score >= properties.minSimilarity()) {
                scores.merge(number.longValue(), score, Math::max);
            }
        }
        if (scores.isEmpty()) {
            return response(List.of(), query.limit());
        }

        // Đọc ACTIVE/giá/kho mới nhất sau khi gọi Google; lọc trước khi lấy top 20/5.
        var current = read.execute(status -> books.findAll(BookSpecification.filtered(query.filters(), null)
                .and((root, criteria, cb) -> root.get("id").in(scores.keySet())))
                .stream().map(mapper::book).toList());
        var matches = current.stream()
                .sorted(Comparator.<BookResponse>comparingDouble(book -> scores.get(book.id())).reversed()
                        .thenComparing(BookResponse::id))
                .limit(query.limit()).toList();
        return response(matches, query.limit());
    }

    private SemanticResponse response(List<BookResponse> items, int limit) {
        return new SemanticResponse(items, limit, new SearchMetadata("READY",
                "Hiển thị tối đa " + limit + " sách phù hợp nhất với nhu cầu.",
                "relevance", "CANDIDATE_WINDOW", limit, false));
    }

    private BusinessException unavailable(String status, String message) {
        return new BusinessException(503, "SEMANTIC_" + status, message);
    }
}
