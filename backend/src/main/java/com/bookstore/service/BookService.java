package com.bookstore.service;

import com.bookstore.entity.Book;
import com.bookstore.repository.*;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.dto.ApiDtos.*;
import com.bookstore.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.*;

import java.util.*;

@Service
public class BookService {
    private final BookRepository books;

    private final CategoryRepository categories;

    private final CatalogMapper mapper;

    public BookService(BookRepository b, CategoryRepository c, CatalogMapper m) {
        books = b;
        categories = c;
        mapper = m;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> categories() {
        return categories.findAll(Sort.by("id")).stream().map(mapper::category).toList();
    }

    @Transactional(readOnly = true)
    public BookResponse detail(Integer id) {
        return mapper.book(active(id));
    }

    public Book active(Integer id) {
        return books.findById(id).filter(b -> "ACTIVE".equals(b.status))
                .orElseThrow(() -> new BusinessException(404, "BOOK_UNAVAILABLE", "Sách không khả dụng."));
    }

}
