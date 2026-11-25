package com.bookstore.repository;

import com.bookstore.entity.Book;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.Pageable;

import java.util.*;

public interface BookRepository extends JpaRepository<Book, Integer>, JpaSpecificationExecutor<Book> {
    @EntityGraph(attributePaths = {"category", "author", "publisher"})
    List<Book> findByStatusOrderByIdAsc(String status, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"category", "author", "publisher"})
    Optional<Book> findById(Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Book b where b.id=:id")
    Optional<Book> lockById(Integer id);

    @Modifying
    @Query("update Book b set b.stock=b.stock-:qty,b.soldQuantity=b.soldQuantity+:qty,b.version=b.version+1 where b.id=:id and b.stock>=:qty and b.status='ACTIVE'")
    int decreaseStock(Integer id, int qty);
}
