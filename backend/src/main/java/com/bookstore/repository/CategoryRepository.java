package com.bookstore.repository;

import com.bookstore.entity.Category;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Integer>, JpaSpecificationExecutor<Category> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.id=:id")
    Optional<Category> lockById(Integer id);

    @Query("select count(c)>0 from Category c where trim(c.name)=:name and (:id is null or c.id<>:id)")
    boolean nameExists(String name,Integer id);

    @Query("select count(c)>0 from Category c where c.slug=:slug and (:id is null or c.id<>:id)")
    boolean slugExists(String slug,Integer id);
}
