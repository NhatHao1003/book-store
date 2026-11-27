package com.bookstore.controller;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.service.CategoryService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;

@RestController
@RequestMapping("/api/admin/categories")
public class AdminCategoryController {
    private final CategoryService categories;
    public AdminCategoryController(CategoryService categories) { this.categories=categories; }

    @GetMapping
    public PageResponse<CategoryRow> list(@RequestParam(required=false) String q,@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) { return categories.list(q,AdminDtos.pageable(page,size)); }

    @PostMapping
    public ResponseEntity<CategoryRow> create(@Valid @RequestBody CategoryWriteRequest request) {
        var result=categories.create(request);
        return ResponseEntity.created(URI.create("/api/admin/categories/"+result.id())).body(result);
    }

    @PutMapping("/{id}")
    public CategoryRow update(@PathVariable Integer id,@Valid @RequestBody CategoryWriteRequest request) { return categories.update(id,request); }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) { categories.delete(id);return ResponseEntity.noContent().build(); }
}
