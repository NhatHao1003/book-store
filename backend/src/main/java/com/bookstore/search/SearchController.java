package com.bookstore.search;

import com.bookstore.exception.BusinessException;
import com.bookstore.search.SearchDtos.SearchRequest;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/books")
public class SearchController {
    private final SearchService search;

    public SearchController(SearchService search) {
        this.search = search;
    }

    @GetMapping
    @Operation(summary = "Tìm sách: keyword hoặc semantic",
            description = "keyword: lọc/sort/phân trang SQL. semantic: tối đa 20 sách theo nhu cầu, không phân trang; AI lỗi trả 503, không tự đổi keyword.")
    public Object list(@Valid @ModelAttribute SearchRequest request) {
        return switch (request.getMode()) {
            case "keyword" -> search.searchKeyword(request);
            case "semantic" -> search.searchByNeed(request);
            default -> throw new BusinessException(400, "INVALID_MODE", "Chọn tìm thông thường hoặc tìm theo nhu cầu.");
        };
    }
}
