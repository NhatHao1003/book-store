package com.bookstore.controller;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.service.BookService;
import com.bookstore.service.AuthorService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;

@RestController
@RequestMapping("/api/admin")
public class AdminBookController {

    private final BookService books;
    private final AuthorService authors;

    public AdminBookController(BookService books, AuthorService authors) {
        this.books = books;
        this.authors = authors;
    }

    @GetMapping("/books")
    public PageResponse<BookDetail> list(@RequestParam(required=false) String q,@RequestParam(required=false) String status,
            @RequestParam(required=false) Integer categoryId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return books.adminList(q,status,categoryId,AdminDtos.pageable(page,size));
    }
    @GetMapping("/books/{id}")
    public BookDetail detail(@PathVariable Integer id){
        return books.adminDetail(id);
    }

    @GetMapping("/catalog-options")
    public CatalogOptions options() {
        return books.catalogOptions();
    }

    @PostMapping("/authors")
    public Option createAuthor(@Valid @RequestBody AuthorCreateRequest request) {
        return authors.findOrCreate(request);
    }

    @PostMapping("/books")
    public ResponseEntity<BookDetail> create(@Valid @RequestBody BookWriteRequest request) {
        var result = books.create(request);
        return ResponseEntity.created(URI.create("/api/admin/books/"+result.id())).body(result);
    }

    @PutMapping("/books/{id}")
    public BookDetail update(@PathVariable Integer id,@Valid @RequestBody BookWriteRequest request) {
        return books.update(id,request);
    }
}
