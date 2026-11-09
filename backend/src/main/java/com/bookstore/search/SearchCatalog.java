package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class SearchCatalog {
    private final BookRepository books;
    private final CatalogMapper mapper;

    public SearchCatalog(BookRepository books, CatalogMapper mapper) {
        this.books = books;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<BookResponse> snapshot(int limit) {
        return books.findByStatusOrderByIdAsc("ACTIVE", PageRequest.of(0, limit + 1))
                .stream().map(mapper::book).toList();
    }
}
