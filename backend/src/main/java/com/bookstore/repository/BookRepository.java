package com.bookstore.repository;

import com.bookstore.entity.Book;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.Pageable;

import java.util.*;

public interface BookRepository extends JpaRepository<Book, Long>, JpaSpecificationExecutor<Book> {
    interface CategoryCount {
        Long getCategoryId();
        long getBookCount();
    }

    @Query("select b.category.id as categoryId,count(b) as bookCount from Book b where b.category.id in :ids group by b.category.id")
    List<CategoryCount> countByCategoryIds(Collection<Long> ids);

    long countByCategoryId(Long categoryId);

    @Query("select b.id from Book b where b.category.id=:categoryId")
    List<Long> findIdsByCategoryId(Long categoryId);

    @EntityGraph(attributePaths = {"category", "author", "publisher"})
    List<Book> findByStatusOrderByIdAsc(String status, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"category", "author", "publisher"})
    Optional<Book> findById(Long id);

    @Override
    @EntityGraph(attributePaths = {"category", "author", "publisher"})
    List<Book> findAllById(Iterable<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Book b where b.id=:id")
    Optional<Book> lockById(Long id);

    @Modifying
    @Query("update Book b set b.stock=b.stock-:qty,b.soldQuantity=b.soldQuantity+:qty,b.version=b.version+1 where b.id=:id and b.stock>=:qty and b.status='ACTIVE'")
    int decreaseStock(Long id, int qty);
}
