package com.bookstore.service;

import com.bookstore.entity.Book;
import com.bookstore.repository.*;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.dto.ApiDtos.*;
import com.bookstore.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.*;

import java.util.*;
import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.entity.*;
import jakarta.persistence.criteria.JoinType;
import org.springframework.data.jpa.domain.Specification;
import java.text.Normalizer;
import java.math.BigDecimal;
import org.springframework.context.ApplicationEventPublisher;
import com.bookstore.search.BookChanged;
import com.bookstore.search.SearchIndexService;

@Service
public class BookService {
    private final BookRepository books;

    private final CategoryRepository categories;

    private final CatalogMapper mapper;
    private final AuthorRepository authors;
    private final PublisherRepository publishers;
    private final ApplicationEventPublisher events;

    public BookService(BookRepository b, CategoryRepository c, CatalogMapper m, AuthorRepository authors, PublisherRepository publishers,ApplicationEventPublisher events) {
        books = b;
        categories = c;
        mapper = m;
        this.authors=authors;
        this.publishers=publishers;
        this.events=events;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> categories() {
        return categories.findAll(Sort.by("id")).stream().map(mapper::category).toList();
    }

    @Transactional(readOnly = true)
    public BookResponse detail(Integer id) {
        return mapper.book(active(id));
    }

    public Book active(Integer id) {
        return books.findById(id).filter(b -> "ACTIVE".equals(b.getStatus()))
                .orElseThrow(() -> new BusinessException(404, "BOOK_UNAVAILABLE", "Sách không khả dụng."));
    }

    @Transactional(readOnly=true)
    public PageResponse<BookDetail> adminList(String q,String status,Integer categoryId,Pageable page) {
        if(status!=null && !Set.of("ACTIVE","INACTIVE").contains(status)) throw invalid();
        Specification<Book> spec=(root,query,cb)-> {
            if(query.getResultType()!=Long.class) { root.fetch("author",JoinType.LEFT); root.fetch("publisher",JoinType.LEFT); root.fetch("category",JoinType.LEFT); }
            var predicates=new ArrayList<jakarta.persistence.criteria.Predicate>();
            if(status!=null) predicates.add(cb.equal(root.get("status"),status));
            if(categoryId!=null) predicates.add(cb.equal(root.get("category").get("id"),categoryId));
            if(q!=null && !q.isBlank()) {
                String term="%"+q.trim().toLowerCase(Locale.ROOT).replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("title")),term,'\\'),cb.like(cb.lower(root.join("author",JoinType.LEFT).get("name")),term,'\\')));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return AdminDtos.page(books.findAll(spec,page).map(this::adminBook));
    }

    @Transactional(readOnly=true)
    public BookDetail adminDetail(Integer id) { return adminBook(require(id)); }

    @Transactional(readOnly=true)
    public CatalogOptions catalogOptions() {
        return new CatalogOptions(categories.findAll(Sort.by("name")).stream().map(c->new Option(c.getId(),c.getName())).toList(),
                authors.findAll(Sort.by("name")).stream().map(a->new Option(a.getId(),a.getName())).toList(),
                publishers.findAll(Sort.by("name")).stream().map(p->new Option(p.getId(),p.getName())).toList());
    }

    @Transactional
    public BookDetail create(BookWriteRequest request) {
        var book=new Book();
        book.setRating(BigDecimal.ZERO);
        String slug=Normalizer.normalize(request.title(),Normalizer.Form.NFD).replaceAll("\\p{M}","")
                .toLowerCase(Locale.ROOT).replace('đ','d').replaceAll("[^a-z0-9]+","-");
        book.setSlug(slug.substring(0,Math.min(slug.length(),450))+"-"+UUID.randomUUID());
        write(book,request);
        books.saveAndFlush(book);
        if("ACTIVE".equals(book.getStatus())) events.publishEvent(new BookChanged(book.getId()));
        return adminBook(book);
    }

    @Transactional
    public BookDetail update(Integer id,BookWriteRequest request) {
        var book=require(id);
        if(request.version()==null || !request.version().equals(book.getVersion()))
            throw new BusinessException(409,"CONCURRENT_CHANGE","Sách vừa thay đổi. Vui lòng tải lại trước khi lưu.");
        String oldStatus=book.getStatus(),oldHash=SearchIndexService.hash(mapper.book(book));
        write(book,request);
        books.flush();
        if(!oldStatus.equals(book.getStatus()) || "ACTIVE".equals(book.getStatus()) && !oldHash.equals(SearchIndexService.hash(mapper.book(book))))
            events.publishEvent(new BookChanged(book.getId()));
        return adminBook(book);
    }

    private void write(Book book,BookWriteRequest r) {
        if(r.title().isBlank() || r.originalPrice().compareTo(r.price())<0) throw invalid();
        book.setTitle(r.title().trim());
        book.setCategory(categories.findById(r.categoryId()).orElseThrow(this::invalid));
        book.setAuthor(r.authorId()==null?null:authors.findById(r.authorId()).orElseThrow(this::invalid));
        book.setPublisher(r.publisherId()==null?null:publishers.findById(r.publisherId()).orElseThrow(this::invalid));
        book.setPrice(r.price()); book.setOriginalPrice(r.originalPrice()); book.setStock(r.stock()); book.setCoverUrl(r.coverUrl());
        book.setDescription(r.description()); book.setBestseller(r.bestseller()); book.setNewRelease(r.newRelease()); book.setStatus(r.status());
    }
    private Book require(Integer id) { return books.findById(id).orElseThrow(()->new BusinessException(404,"BOOK_NOT_FOUND","Không tìm thấy sách.")); }
    private BusinessException invalid() { return new BusinessException(400,"INVALID_BOOK","Thông tin sách hoặc quan hệ dữ liệu không hợp lệ."); }
    private BookDetail adminBook(Book b) {
        return new BookDetail(b.getId(),b.getTitle(),b.getCategory()==null?null:b.getCategory().getId(),b.getAuthor()==null?null:b.getAuthor().getId(),
                b.getPublisher()==null?null:b.getPublisher().getId(),b.getAuthor()==null?null:b.getAuthor().getName(),b.getCategory()==null?null:b.getCategory().getName(),
                b.getPrice(),b.getOriginalPrice(),b.getStock(),b.getCoverUrl(),b.getDescription(),b.isBestseller(),b.isNewRelease(),b.getStatus(),b.getVersion());
    }

}
