package com.bookstore.controller;

import com.bookstore.service.BookService;
import com.bookstore.dto.ApiDtos.*;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/books")
public class BookController {
    private final BookService books;

    public BookController(BookService b) {
        books = b;
    }

    @GetMapping("/{id}")
    public BookResponse detail(@PathVariable Integer id) {
        return books.detail(id);
    }
}
