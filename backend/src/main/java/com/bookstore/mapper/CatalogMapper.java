package com.bookstore.mapper;

import com.bookstore.entity.*;
import com.bookstore.dto.ApiDtos.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface CatalogMapper {
    @Mapping(target = "author", source = "author.name")
    @Mapping(target = "publisher", source = "publisher.name")
    @Mapping(target = "category", source = "category.name")
    @Mapping(target = "categoryId", source = "category.id")
    BookResponse book(Book book);

    CategoryResponse category(Category category);

    AccountResponse account(Account account);
}
