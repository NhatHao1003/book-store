package com.bookstore.admin;

import com.bookstore.entity.Book;
import jakarta.persistence.Column;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AdminBookSchemaTest {
    @Test
    void mapsRequiredSlugColumn() throws Exception {
        var field = Book.class.getDeclaredField("slug");
        assertEquals(String.class, field.getType());
        assertEquals(500, field.getAnnotation(Column.class).length());
    }
}
