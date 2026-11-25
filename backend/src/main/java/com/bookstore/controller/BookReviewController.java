package com.bookstore.controller;

import com.bookstore.dto.ReviewDtos.*;
import com.bookstore.service.BookReviewService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.net.URI;

@RestController
@RequestMapping("/api/books/{bookId}/reviews")
public class BookReviewController {
    private final BookReviewService reviews;
    public BookReviewController(BookReviewService reviews) { this.reviews = reviews; }
    @GetMapping
    public Page list(@PathVariable Integer bookId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return reviews.list(bookId, page, size);
    }
    @GetMapping("/me")
    public ResponseEntity<Mine> mine(@PathVariable Integer bookId, Authentication auth) {
        var review = reviews.getMine(bookId, (Long) auth.getPrincipal());
        return review == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(review);
    }
    @PostMapping
    public ResponseEntity<Mine> create(@PathVariable Integer bookId, Authentication auth, @Valid @RequestBody Create request) {
        return ResponseEntity.created(URI.create("/api/books/" + bookId + "/reviews/me"))
                .body(reviews.create(bookId, (Long) auth.getPrincipal(), request));
    }
    @PutMapping("/me")
    public Mine update(@PathVariable Integer bookId, Authentication auth, @Valid @RequestBody Update request) {
        return reviews.update(bookId, (Long) auth.getPrincipal(), request);
    }
    @DeleteMapping("/me")
    public ResponseEntity<Void> delete(@PathVariable Integer bookId, Authentication auth) {
        reviews.delete(bookId, (Long) auth.getPrincipal()); return ResponseEntity.noContent().build();
    }
}
