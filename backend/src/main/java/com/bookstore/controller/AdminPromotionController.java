package com.bookstore.controller;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.service.PromotionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/promotions")
public class AdminPromotionController {
    private final PromotionService promotions;
    public AdminPromotionController(PromotionService promotions) { this.promotions=promotions; }
    @GetMapping public PageResponse<PromotionRow> list(@RequestParam(required=false) String q,
            @RequestParam(required=false) String status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return promotions.adminList(q,status,AdminDtos.pageable(page,size));
    }
    @GetMapping("/{id}") public PromotionRow detail(@PathVariable Long id) { return promotions.adminDetail(id); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public PromotionRow create(@Valid @RequestBody PromotionCreateRequest r) { return promotions.create(r); }
    @PutMapping("/{id}") public PromotionRow update(@PathVariable Long id,@Valid @RequestBody PromotionUpdateRequest r) { return promotions.update(id,r); }
    @PutMapping("/{id}/status") public PromotionRow status(@PathVariable Long id,@Valid @RequestBody PromotionStatusRequest r) { return promotions.setActive(id,r.active()); }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        promotions.delete(id);
        return ResponseEntity.noContent().build();
    }
}
