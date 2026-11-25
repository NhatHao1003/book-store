package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.exception.BusinessException;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public final class SearchDtos {
    private SearchDtos() {
    }

    // Một DTO cho form tìm kiếm; page/sort chỉ dùng trong chế độ keyword.
    public static class SearchRequest {
        private String mode = "keyword";
        @Size(max = 500)
        private String q = "";
        @Positive
        private Integer categoryId;
        @DecimalMin("0")
        private BigDecimal minPrice;
        @DecimalMin("0")
        private BigDecimal maxPrice;
        private boolean inStock;
        private String sort = "newest";
        private int page;
        private int size = 15;

        public String getMode() {
            return mode;
        }
        public void setMode(String mode) {
            this.mode = mode;
        }
        public String getQ() {
            return q;
        }
        public void setQ(String q) {
            this.q = q == null ? "" : q.trim();
        }
        public Integer getCategoryId() {
            return categoryId;
        }
        public void setCategoryId(Integer categoryId) {
            this.categoryId = categoryId;
        }
        public BigDecimal getMinPrice() {
            return minPrice;
        }
        public void setMinPrice(BigDecimal minPrice) {
            this.minPrice = minPrice;
        }
        public BigDecimal getMaxPrice() {
            return maxPrice;
        }
        public void setMaxPrice(BigDecimal maxPrice) {
            this.maxPrice = maxPrice;
        }
        public boolean isInStock() {
            return inStock;
        }
        public void setInStock(boolean inStock) {
            this.inStock = inStock;
        }
        public String getSort() {
            return sort;
        }
        public void setSort(String sort) {
            this.sort = sort;
        }
        public int getPage() {
            return page;
        }
        public void setPage(int page) {
            this.page = page;
        }
        public int getSize() {
            return size;
        }
        public void setSize(int size) {
            this.size = size;
        }

        public BookFilters filters() {
            return new BookFilters(categoryId, minPrice, maxPrice, inStock);
        }
    }

    public record BookFilters(Integer categoryId, BigDecimal minPrice, BigDecimal maxPrice, boolean inStock) {
        public void validate() {
            if (categoryId != null && categoryId < 1
                    || minPrice != null && minPrice.signum() < 0
                    || maxPrice != null && maxPrice.signum() < 0
                    || minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
                throw new BusinessException(400, "INVALID_FILTER", "Bộ lọc sách không hợp lệ.");
            }
        }
    }

    public record SemanticQuery(String q, BookFilters filters, int limit) {
        public SemanticQuery {
            q = q == null ? "" : q.trim();
            if (q.isBlank() || q.length() > 500 || limit < 1 || limit > 20 || filters == null) {
                throw new BusinessException(400, "INVALID_QUERY", "Nhập nhu cầu tối đa 500 ký tự; giới hạn từ 1 đến 20 sách.");
            }
            filters.validate();
        }
    }

    public record SearchMetadata(String mode, String status, String message) {
    }

    public record CatalogResponse(List<BookResponse> items, int page, int size, long totalItems,
                                  int totalPages, SearchMetadata search) {
    }

    public record SemanticResponse(List<BookResponse> items, int limit, SearchMetadata search) {
    }
}
