package com.bookstore.controller;

import com.bookstore.dto.ReviewDtos.*;
import com.bookstore.service.BookReviewService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/reviews")
public class AdminReviewController {
    private final BookReviewService reviews;
    public AdminReviewController(BookReviewService reviews) { this.reviews = reviews; }
    @GetMapping
    public AdminPage list(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page,
                          @RequestParam(defaultValue = "10") int size) { return reviews.queue(status, page, size); }
    @PutMapping("/{id}/moderation")
    public Mine moderate(@PathVariable Long id, Authentication auth, @Valid @RequestBody Moderation request) {
        return reviews.moderate(id, (Long) auth.getPrincipal(), request);
    }
}
