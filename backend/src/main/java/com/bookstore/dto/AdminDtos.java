package com.bookstore.dto;

import com.bookstore.exception.BusinessException;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import java.io.IOException;

public final class AdminDtos {
    private AdminDtos() {}

    public record AuthorCreateRequest(@NotBlank @Size(max=255) String name) {
        public AuthorCreateRequest {
            name = name == null ? null : java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFC)
                    .replaceAll("(?U)\\s+", " ").strip();
        }
    }

    public record CategoryWriteRequest(@NotBlank @Size(max=150) String name,
            @NotBlank @Size(max=150) @Pattern(regexp="^[a-z0-9]+(?:-[a-z0-9]+)*$") String slug) {
        public CategoryWriteRequest { name=name==null?null:name.trim(); slug=slug==null?null:slug.trim(); }
    }
    public record CategoryRow(Integer id,String name,String slug,long bookCount) {}
    public record PromotionCreateRequest(@NotBlank @Size(max=50) @Pattern(regexp="[A-Z0-9_-]+") String code,
            @NotBlank @Size(max=255) String name,
            @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("100") @Digits(integer=3,fraction=2) BigDecimal discountValue,
            @NotNull @DecimalMin("0") @Digits(integer=13,fraction=0) BigDecimal minOrderValue,
            @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=13,fraction=0) BigDecimal maxDiscountAmount,
            @NotNull @Min(1) Integer usageLimit,
            @NotNull @JsonDeserialize(using=OffsetInstantDeserializer.class) Instant startAt,
            @NotNull @JsonDeserialize(using=OffsetInstantDeserializer.class) Instant endAt,@NotNull Boolean active) {
        public PromotionCreateRequest { code=code==null?null:code.trim().toUpperCase(java.util.Locale.ROOT); name=name==null?null:name.trim(); }
    }
    public record PromotionUpdateRequest(@NotBlank @Size(max=255) String name,
            @NotNull @DecimalMin(value="0",inclusive=false) @DecimalMax("100") @Digits(integer=3,fraction=2) BigDecimal discountValue,
            @NotNull @DecimalMin("0") @Digits(integer=13,fraction=0) BigDecimal minOrderValue,
            @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=13,fraction=0) BigDecimal maxDiscountAmount,
            @NotNull @Min(1) Integer usageLimit,
            @NotNull @JsonDeserialize(using=OffsetInstantDeserializer.class) Instant startAt,
            @NotNull @JsonDeserialize(using=OffsetInstantDeserializer.class) Instant endAt,@NotNull Boolean active) {
        public PromotionUpdateRequest { name=name==null?null:name.trim(); }
    }
    public record PromotionStatusRequest(@NotNull Boolean active) {}
    public static class OffsetInstantDeserializer extends JsonDeserializer<Instant> {
        @Override public Instant deserialize(JsonParser parser,DeserializationContext context) throws IOException {
            if(parser.hasToken(JsonToken.VALUE_STRING)) {
                try { return java.time.OffsetDateTime.parse(parser.getText()).toInstant(); }
                catch(java.time.format.DateTimeParseException ignored) { }
            }
            throw InvalidFormatException.from(parser,"Thời gian phải là ISO timestamp có múi giờ.",parser.getText(),Instant.class);
        }
    }
    public record PromotionRow(Long id,String code,String name,String discountType,BigDecimal discountValue,
            BigDecimal minOrderValue,BigDecimal maxDiscountAmount,int usageLimit,int usedCount,
            Instant startAt,Instant endAt,boolean active,String status) {}

    public record BookWriteRequest(@NotBlank @Size(max=500) String title, @NotNull @Positive Integer categoryId,
            @Positive Integer authorId, @Positive Integer publisherId,
            @NotNull @DecimalMin(value="0",inclusive=false) @Digits(integer=10,fraction=2) BigDecimal price,
            @NotNull @DecimalMin("0") @Digits(integer=10,fraction=2) BigDecimal originalPrice,
            @NotNull @Min(0) Integer stock, @NotBlank @Size(max=2000) @Pattern(regexp="https?://[^\\s]+") String coverUrl,
            @Size(max=20000) String description, @NotNull Boolean bestseller, @NotNull Boolean newRelease,
            @NotNull @Pattern(regexp="ACTIVE|INACTIVE") String status, @PositiveOrZero Long version) {}

    public record BookDetail(Integer id,String title,Integer categoryId,Integer authorId,Integer publisherId,
            String author,String category,BigDecimal price,BigDecimal originalPrice,int stock,String coverUrl,
            String description,boolean bestseller,boolean newRelease,String status,Long version) {}
    public record Option(Integer id,String name) {}
    public record CatalogOptions(List<Option> categories,List<Option> authors,List<Option> publishers) {}
    public record StatusRequest(@NotNull @Pattern(regexp="ACTIVE|BLOCKED") String status) {}
    public record AccountRow(Long id,String fullName,String email,String phone,String address,String status) {}
    public record OrderStatusRequest(@NotNull String expectedStatus,@NotNull String targetStatus,@Size(max=255) String reason) {}
    public record OrderRow(Long id,String code,String receiverName,BigDecimal total,String status,String paymentStatus,
            String paymentMethod,Instant createdAt) {}
    public record OrderHistoryRow(String status,Long changedBy,String changedByName,Instant changedAt,String note) {}
    public record OrderDetail(ApiDtos.OrderResponse order,String email,String receiverPhone,String shippingAddress,
            String note,List<OrderHistoryRow> history) {}

    public static Pageable pageable(int page,int size) {
        if(page<0 || size<1 || size>100) throw new BusinessException(400,"INVALID_PAGE","Trang hoặc số dòng không hợp lệ.");
        return PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"id"));
    }
    public static <T> ApiDtos.PageResponse<T> page(Page<T> result) {
        return new ApiDtos.PageResponse<>(result.getContent(),result.getNumber(),result.getSize(),result.getTotalElements(),result.getTotalPages());
    }
}
