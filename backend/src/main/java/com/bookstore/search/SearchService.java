package com.bookstore.search;

import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.BookSpecification;
import com.bookstore.search.SearchDtos.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
            case "newest", "featured", "relevance" -> Sort.by("id").descending();
            default -> throw new BusinessException(400, "INVALID_SORT", "Thứ tự sắp xếp không hợp lệ.");
        };
        var result = books.findAll(BookSpecification.filtered(request.filters(), request.getQ()),
                PageRequest.of(request.getPage(), request.getSize(), sort));
        String status = request.getQ().isBlank() ? "EMPTY_QUERY" : "READY";
        return new CatalogResponse(result.map(mapper::book).getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(),
                new SearchMetadata("keyword", status, "Tìm theo tên sách, tác giả, thể loại, nhà xuất bản và mô tả."));
    }

    public SemanticResponse searchByNeed(SearchRequest request) {
        return semantic.search(new SemanticQuery(request.getQ(), request.filters(), 20));
    }
}
