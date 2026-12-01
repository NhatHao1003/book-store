package com.bookstore.service;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.entity.Category;
import com.bookstore.exception.BusinessException;
import com.bookstore.repository.*;
import com.bookstore.search.BookChanged;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class CategoryService {
    private final CategoryRepository categories;
    private final BookRepository books;
    private final ApplicationEventPublisher events;
    public CategoryService(CategoryRepository categories,BookRepository books,ApplicationEventPublisher events) {
        this.categories=categories;this.books=books;this.events=events;
    }

    @Transactional(readOnly=true)
    public PageResponse<CategoryRow> list(String q,Pageable page) {
        Specification<Category> filter=(root,query,cb)-> {
            if(q==null || q.isBlank()) return cb.conjunction();
            String pattern="%"+q.trim().toLowerCase(Locale.ROOT)+"%";
            return cb.or(cb.like(cb.lower(root.get("name")),pattern),cb.like(cb.lower(root.get("slug")),pattern));
        };
        var result=categories.findAll(filter,page);
        var counts=new HashMap<Integer,Long>();
        if(!result.isEmpty()) books.countByCategoryIds(result.getContent().stream().map(c->c.getId()).toList())
                .forEach(count->counts.put(count.getCategoryId(),count.getBookCount()));
        return AdminDtos.page(result.map(c->row(c,counts.getOrDefault(c.getId(),0L))));
    }

    @Transactional
    public CategoryRow create(CategoryWriteRequest request) {
        checkDuplicate(request,null);
        var category=new Category();category.setName(request.name());category.setSlug(request.slug());
        categories.saveAndFlush(category);
        return row(category,0);
    }

    @Transactional
    public CategoryRow update(Integer id,CategoryWriteRequest request) {
        var category=require(id);checkDuplicate(request,id);
        boolean renamed=!Objects.equals(category.getName(),request.name());
        category.setName(request.name());category.setSlug(request.slug());categories.flush();
        if(renamed) books.findIdsByCategoryId(id).forEach(bookId->events.publishEvent(new BookChanged(bookId)));
        return row(category,books.countByCategoryId(id));
    }

    @Transactional
    public void delete(Integer id) {
        var category=categories.lockById(id).orElseThrow(()->new BusinessException(404,"CATEGORY_NOT_FOUND","Không tìm thấy thể loại."));
        if(books.countByCategoryId(id)>0) throw new BusinessException(409,"CATEGORY_IN_USE","Không thể xóa thể loại vì còn sách liên kết, bao gồm sách ngừng bán.");
        categories.delete(category);categories.flush();
    }

    private void checkDuplicate(CategoryWriteRequest request,Integer id) {
        if(categories.nameExists(request.name(),id)) throw new BusinessException(409,"CATEGORY_NAME_EXISTS","Tên thể loại đã tồn tại.");
        if(categories.slugExists(request.slug(),id)) throw new BusinessException(409,"CATEGORY_SLUG_EXISTS","Slug thể loại đã tồn tại.");
    }
    private Category require(Integer id) {
        return categories.findById(id).orElseThrow(()->new BusinessException(404,"CATEGORY_NOT_FOUND","Không tìm thấy thể loại."));
    }
    private CategoryRow row(Category category,long count) { return new CategoryRow(category.getId(),category.getName(),category.getSlug(),count); }
}
