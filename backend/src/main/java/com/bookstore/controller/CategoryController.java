package com.bookstore.controller;

import com.bookstore.service.BookService;
import com.bookstore.dto.ApiDtos.CategoryResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class CategoryController {
    private final BookService books;

    public CategoryController(BookService b) {
        books = b;
    }

    @GetMapping("/api/categories")
    public List<CategoryResponse> list() {
        return books.categories();
    }

    @GetMapping("/api/ping")
    public java.util.Map<String, String> ping() {
        return java.util.Map.of("status", "ok");
    }
}
