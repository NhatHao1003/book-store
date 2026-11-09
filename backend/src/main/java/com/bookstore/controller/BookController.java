package com.bookstore.controller;

import com.bookstore.service.BookService;
import com.bookstore.dto.ApiDtos.*;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/books")
public class BookController {
    private final BookService books;

    public BookController(BookService b) {
        books = b;
    }

    @GetMapping
    @Operation(summary = "Tìm và duyệt sách",
            description = "Tìm kết hợp ngữ nghĩa và từ khóa qua Ollama/MariaDB Vector; tự dùng từ khóa khi AI tắt hoặc lỗi. "
                    + "q tối đa 500 ký tự; sort hỗ trợ relevance, featured, newest, price_asc, price_desc, title_asc. "
                    + "Response search cho biết cách tìm thực tế; ACTIVE/giá/kho và phân trang do backend xử lý.")
    public BookSearchResponse list(@RequestParam(defaultValue = "") String q,
                                           @RequestParam(required = false) Integer categoryId,
                                           @RequestParam(required = false) BigDecimal minPrice,
                                           @RequestParam(required = false) BigDecimal maxPrice,
                                           @RequestParam(defaultValue = "false") boolean inStock,
                                           @RequestParam(defaultValue = "relevance") String sort,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "12") int size) {
        return books.search(q, categoryId, minPrice, maxPrice, inStock, sort, page, size);
    }

    @GetMapping("/{id}")
    public BookResponse detail(@PathVariable Integer id) {
        return books.detail(id);
    }
}
