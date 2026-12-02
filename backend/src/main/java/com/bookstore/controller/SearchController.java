package com.bookstore.controller;

import com.bookstore.dto.SearchDtos.CatalogResponse;
import com.bookstore.dto.SearchDtos.SearchRequest;
import com.bookstore.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/books")
public class SearchController {
    private final SearchService search;
    public SearchController(SearchService search) { this.search = search; }

    @GetMapping
    @Operation(summary = "Tìm sách kết hợp từ khóa và nhu cầu",
            description = "Một danh sách có phân trang; truy vấn rỗng duyệt SQL, tìm kiếm giới hạn cửa sổ 100 sách phù hợp.")
    public CatalogResponse list(@Valid @ModelAttribute SearchRequest request) {
        return search.search(request);
    }
}
