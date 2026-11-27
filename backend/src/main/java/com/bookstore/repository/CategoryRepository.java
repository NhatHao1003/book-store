package com.bookstore.repository;

import com.bookstore.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface CategoryRepository extends JpaRepository<Category, Integer>, JpaSpecificationExecutor<Category> {
    @Query("select count(c)>0 from Category c where trim(c.name)=:name and (:id is null or c.id<>:id)")
    boolean nameExists(String name,Integer id);

    @Query("select count(c)>0 from Category c where c.slug=:slug and (:id is null or c.id<>:id)")
    boolean slugExists(String slug,Integer id);
}
