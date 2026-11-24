package com.bookstore.search;

import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.BookSpecification;
import com.bookstore.repository.FeaturedBookSpecification;
import com.bookstore.search.SearchDtos.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.Instant;

@Service
public class SearchService {
    private final BookRepository books;
    private final CatalogMapper mapper;
    private final SemanticSearchService semantic;

    public SearchService(BookRepository books, CatalogMapper mapper, SemanticSearchService semantic) {
        this.books = books;
        this.mapper = mapper;
        this.semantic = semantic;
    }

    @Transactional(readOnly = true)
    public CatalogResponse searchKeyword(SearchRequest request) {
        request.filters().validate();
        if (request.getPage() < 0 || request.getSize() < 1 || request.getSize() > 48) {
            throw new BusinessException(400, "INVALID_PAGE", "Phân trang không hợp lệ.");
        }
        Sort sort = switch (request.getSort()) {
            case "price_asc" -> Sort.by("price").ascending().and(Sort.by("id"));
            case "price_desc" -> Sort.by("price").descending().and(Sort.by("id"));
            case "title_asc" -> Sort.by("title").and(Sort.by("id"));
            case "featured" -> Sort.unsorted();
            case "newest", "relevance" -> Sort.by("id").descending();
            default -> throw new BusinessException(400, "INVALID_SORT", "Thứ tự sắp xếp không hợp lệ.");
        };
        var specification = BookSpecification.filtered(request.filters(), request.getQ());
        if ("featured".equals(request.getSort())) {
            var now = Instant.now();
            specification = specification.and(FeaturedBookSpecification.ranked(now.minus(Duration.ofDays(30)), now));
        }
        var result = books.findAll(specification,
                PageRequest.of(request.getPage(), request.getSize(), sort));
        String status = request.getQ().isBlank() ? "EMPTY_QUERY" : "READY";
        return new CatalogResponse(result.map(mapper::book).getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(),
                new SearchMetadata("keyword", status, "featured".equals(request.getSort())
                        ? "Sách còn hàng, xếp theo mức độ quan tâm và đặt mua trong 30 ngày qua. Cùng điểm ưu tiên sách mới thêm vào danh mục."
                        : "Tìm theo tên sách, tác giả, thể loại, nhà xuất bản và mô tả."));
    }

    public SemanticResponse searchByNeed(SearchRequest request) {
        return semantic.search(new SemanticQuery(request.getQ(), request.filters(), 20));
    }
}
