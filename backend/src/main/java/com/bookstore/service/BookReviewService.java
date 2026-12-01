package com.bookstore.service;

import com.bookstore.dto.ReviewDtos.*;
import com.bookstore.entity.*;
import com.bookstore.exception.BusinessException;
import com.bookstore.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.time.Instant;
import java.util.*;

@Service
public class BookReviewService {
    private final BookReviewRepository reviews;
    private final BookRepository books;
    private final AccountRepository accounts;
    public BookReviewService(BookReviewRepository reviews, BookRepository books, AccountRepository accounts) {
        this.reviews = reviews; this.books = books; this.accounts = accounts;
    }

    private Book book(Integer id, boolean lock) {
        Book b = (lock ? books.lockById(id) : books.findById(id))
                .orElseThrow(() -> new BusinessException(404, "BOOK_NOT_FOUND", "Không tìm thấy sách."));
        if (!"ACTIVE".equals(b.getStatus())) throw new BusinessException(404, "BOOK_NOT_FOUND", "Không tìm thấy sách.");
        return b;
    }
    private PageRequest pagination(int page, int size) {
        if (page < 0 || size < 1 || size > 50) throw new BusinessException(400, "INVALID_PAGE", "Trang không hợp lệ; kích thước từ 1 đến 50.");
        return PageRequest.of(page, size);
    }
    private static String name(String value) { return value == null || value.isBlank() ? "Độc giả" : value; }
    private BookReview own(Integer bookId, Long accountId) {
        return reviews.findByBookIdAndAccountId(bookId, accountId)
                .orElseThrow(() -> new BusinessException(404, "REVIEW_NOT_FOUND", "Bạn chưa đánh giá cuốn sách này."));
    }
    private static void version(BookReview r, Long version) {
        if (!Objects.equals(r.getVersion(), version)) throw new BusinessException(409, "REVIEW_CONFLICT", "Đánh giá đã thay đổi. Vui lòng tải lại trước khi sửa.");
    }
    private Mine mine(BookReview r) {
        String displayName = accounts.findById(r.getAccountId()).map(a -> name(a.getFullName())).orElse("Độc giả");
        boolean verified = reviews.verifiedAccounts(r.getBookId(), List.of(r.getAccountId())).contains(r.getAccountId());
        return new Mine(r.getId(), displayName, r.getRating(), r.getComment(), verified, r.getCreatedAt(), r.getUpdatedAt(), r.getStatus(), r.getVersion());
    }
    private Summary summary(Integer bookId) {
        Map<Integer, Long> stars = new LinkedHashMap<>();
        for (int i = 1; i <= 5; i++) stars.put(i, 0L);
        long total = 0, sum = 0;
        for (var row : reviews.stars(bookId)) {
            stars.put(row.getRating(), row.getTotal());
            total += row.getTotal(); sum += row.getRating() * row.getTotal();
        }
        return new Summary(total == 0 ? null : BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP), total, stars);
    }
    private void refresh(Book b) {
        reviews.flush();
        var summary = summary(b.getId());
        b.setRating(summary.averageRating() == null ? BigDecimal.ZERO : summary.averageRating());
        b.setReviewCount(Math.toIntExact(summary.reviewCount()));
    }

    @Transactional(readOnly = true)
    public Page list(Integer bookId, int page, int size) {
        var request = pagination(page, size);
        book(bookId, false);
        var rows = reviews.visible(bookId, request);
        Set<Long> ids = new HashSet<>(); rows.forEach(r -> ids.add(r.getAccountId()));
        Set<Long> verified = ids.isEmpty() ? Set.of() : reviews.verifiedAccounts(bookId, ids);
        return new Page(rows.stream().map(r -> new Item(r.getId(), name(r.getDisplayName()), r.getRating(), r.getComment(),
                verified.contains(r.getAccountId()), r.getCreatedAt(), r.getUpdatedAt())).toList(), page, size,
                rows.getTotalElements(), rows.getTotalPages(), summary(bookId));
    }
    @Transactional(readOnly = true)
    public Mine getMine(Integer bookId, Long accountId) {
        book(bookId, false);
        return reviews.findByBookIdAndAccountId(bookId, accountId).map(this::mine).orElse(null);
    }
    @Transactional
    public Mine create(Integer bookId, Long accountId, Create request) {
        Book b = book(bookId, true);
        if (reviews.findByBookIdAndAccountId(bookId, accountId).isPresent())
            throw new BusinessException(409, "REVIEW_ALREADY_EXISTS", "Bạn đã đánh giá sách này. Hãy sửa đánh giá hiện có.");
        var r = new BookReview(); r.setBookId(bookId); r.setAccountId(accountId);
        r.setRating(request.rating().intValueExact()); r.setComment(request.comment().strip());
        r.setUpdatedAt(Instant.now());
        r.setCreatedAt(r.getUpdatedAt());
        reviews.saveAndFlush(r); refresh(b);
        return mine(r);
    }
    @Transactional
    public Mine update(Integer bookId, Long accountId, Update request) {
        Book b = book(bookId, true);
        var r = own(bookId, accountId); version(r, request.version());
        r.setRating(request.rating().intValueExact()); r.setComment(request.comment().strip());
        r.setUpdatedAt(Instant.now()); // A hidden review stays hidden when edited by its author.
        refresh(b);
        return mine(r);
    }
    @Transactional
    public void delete(Integer bookId, Long accountId) {
        Book b = book(bookId, true);
        reviews.delete(own(bookId, accountId)); refresh(b);
    }
    @Transactional(readOnly = true)
    public AdminPage queue(String status, int page, int size) {
        if (status != null && !Set.of("VISIBLE", "HIDDEN").contains(status))
            throw new BusinessException(400, "INVALID_REVIEW_STATUS", "Trạng thái không hợp lệ.");
        var rows = reviews.moderationQueue(status, pagination(page, size));
        return new AdminPage(rows.stream().map(r -> new AdminItem(r.getId(), r.getBookId(), r.getBookTitle(), name(r.getDisplayName()),
                r.getRating(), r.getComment(), r.getStatus(), r.getModerationReason(), r.getVersion())).toList(), page, size, rows.getTotalElements(), rows.getTotalPages());
    }
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Mine moderate(Long id, Long adminId, Moderation request) {
        // Read only the book ID before taking the shared Book -> Review lock order.
        Integer bookId = reviews.bookIdForReview(id).orElseThrow(() -> new BusinessException(404, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá."));
        Book b = books.lockById(bookId).orElseThrow(() -> new BusinessException(404, "BOOK_NOT_FOUND", "Không tìm thấy sách."));
        var r = reviews.lockById(id).orElseThrow(() -> new BusinessException(404, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá."));
        version(r, request.version());
        r.setStatus(request.status()); r.setModerationReason(request.reason().strip());
        r.setModeratedBy(adminId); r.setModeratedAt(Instant.now()); r.setUpdatedAt(r.getModeratedAt());
        refresh(b);
        return mine(r);
    }
}
