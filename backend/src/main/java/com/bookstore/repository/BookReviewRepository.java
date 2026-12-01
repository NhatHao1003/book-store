package com.bookstore.repository;

import com.bookstore.entity.BookReview;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import java.util.*;

public interface BookReviewRepository extends JpaRepository<BookReview, Long> {
    boolean existsByAccountId(Long accountId);

    Optional<BookReview> findByBookIdAndAccountId(Integer bookId, Long accountId);
    @Query("select r.bookId from BookReview r where r.id=:id")
    Optional<Integer> bookIdForReview(Long id);
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from BookReview r where r.id=:id")
    Optional<BookReview> lockById(Long id);
    interface Row {
        Long getId();
        String getDisplayName();
        int getRating();
        String getComment();
        java.time.Instant getCreatedAt();
        java.time.Instant getUpdatedAt();
        Long getAccountId();
    }
    interface Stars { int getRating(); long getTotal(); }
    interface AdminRow {
        Long getId(); Integer getBookId(); String getBookTitle(); String getDisplayName();
        int getRating(); String getComment(); String getStatus(); String getModerationReason(); Long getVersion();
    }
    @Query(value = "select r.id as id, a.fullName as displayName, r.rating as rating, r.comment as comment, r.createdAt as createdAt, r.updatedAt as updatedAt, r.accountId as accountId from BookReview r, Account a where r.accountId=a.id and r.bookId=:bookId and r.status='VISIBLE' order by r.createdAt desc, r.id desc",
           countQuery = "select count(r) from BookReview r where r.bookId=:bookId and r.status='VISIBLE'")
    Page<Row> visible(Integer bookId, Pageable pageable);

    @Query("select r.rating as rating, count(r) as total from BookReview r where r.bookId=:bookId and r.status='VISIBLE' group by r.rating")
    List<Stars> stars(Integer bookId);

    // One query for all reviewers on the page; the browser never supplies purchase status.
    @Query("select distinct o.accountId from Order o join o.items i where o.accountId in :accountIds and o.status='DELIVERED' and i.bookId=:bookId and i.quantity>0")
    Set<Long> verifiedAccounts(Integer bookId, Collection<Long> accountIds);

    @Query(value = "select r.id as id, r.bookId as bookId, b.title as bookTitle, a.fullName as displayName, r.rating as rating, r.comment as comment, r.status as status, r.moderationReason as moderationReason, r.version as version from BookReview r, Book b, Account a where r.bookId=b.id and r.accountId=a.id and (:status is null or r.status=:status) order by r.createdAt desc, r.id desc",
           countQuery = "select count(r) from BookReview r where (:status is null or r.status=:status)")
    Page<AdminRow> moderationQueue(String status, Pageable pageable);
}
