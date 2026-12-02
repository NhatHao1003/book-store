package com.bookstore.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

public final class ApiDtos {
    public record AvailableVoucher(Long id,String code,String name,String discountType,BigDecimal discountValue,
            BigDecimal minOrderValue,BigDecimal maxDiscountAmount,LocalDateTime endAt,boolean eligible,
            String reasonCode,BigDecimal missingAmount,BigDecimal discountAmount) {}
    private ApiDtos() {
    }

    public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
    }

    public record CategoryResponse(Long id, String name, String slug) {
    }

    public record BookResponse(Long id, String title, String author, String publisher, String category,
                               Long categoryId, BigDecimal price, BigDecimal originalPrice, int stock,
                               String coverUrl,
                               BigDecimal rating, String description, boolean bestseller, boolean newRelease, int reviewCount) {
    }

    public record RegisterRequest(@NotBlank @Size(max = 150) String fullName,
                                  @NotBlank @Email @Size(max = 255) String email,
                                  @NotBlank @Pattern(regexp = "0[0-9]{9}") String phone,
                                  @NotBlank @Size(min = 6, max = 72) String password,
                                  @NotBlank @Size(min = 6, max = 72) String confirmPassword) {
        public RegisterRequest {
            fullName = fullName == null ? null : fullName.trim();
            email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
            phone = phone == null ? null : phone.trim();
        }
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
        public LoginRequest {
            email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record RegistrationResponse(String status, String message) {
    }

    public record VerifyEmailRequest(@NotBlank @Email @Size(max = 255) String email,
                                     @NotBlank @Pattern(regexp = "[0-9]{6}") String code) {
        public VerifyEmailRequest {
            email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record VerificationResponse(String message) {
    }

    public record ResendVerificationRequest(@NotBlank @Email @Size(max = 255) String email) {
        public ResendVerificationRequest {
            email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record AccountResponse(Long id, String fullName, String email, String phone, String address, String role) {
    }

    public record AuthResponse(String token, AccountResponse user) {
    }

    public record CartItemRequest(@NotNull @Positive Long bookId, @Min(1) @Max(999) int quantity) {
    }

    public record QuantityRequest(@Min(1) @Max(999) int quantity) {
    }

    public record CartItemResponse(BookResponse book, int quantity, BigDecimal lineTotal, boolean available) {
    }

    public record CartResponse(List<CartItemResponse> items, int count, BigDecimal subtotal, BigDecimal shippingFee,
                               BigDecimal discountAmount, BigDecimal total, String promotionCode,
                               BigDecimal freeShippingThreshold) {
    }

    public record PromotionRequest(@NotBlank @Size(max = 50) String code) {
    }

    public record PromotionResponse(boolean valid, BigDecimal discountAmount, String message, CartResponse cart) {
    }

    public record CheckoutRequest(@NotBlank @Size(min = 2, max = 150) String receiverName,
                                  @NotBlank @Pattern(regexp = "0\\d{9}") String receiverPhone,
                                  @NotBlank @Email @Size(max = 255) String email,
                                  @NotBlank @Size(min = 10, max = 1000) String shippingAddress,
                                  @Size(max = 500) String note,
                                  @NotBlank @Pattern(regexp = "COD|SEPAY") String paymentMethod,
                                  @Size(max = 50) String promotionCode) {
    }

    public record OrderItemResponse(Long bookId, String bookTitle, BigDecimal unitPrice, int quantity,
                                    BigDecimal lineTotal) {
    }

    public record OrderResponse(Long id, String code, String receiverName, String receiverPhone,
                                String shippingAddress, String note, int count, BigDecimal subtotal,
                                BigDecimal discountAmount, BigDecimal shippingFee, BigDecimal total, String status,
                                String paymentStatus,
                                String paymentMethod, LocalDateTime createdAt, List<OrderItemResponse> items) {
    }

    public record UpdateProfileRequest(@NotBlank @Size(max = 150) String fullName,
                                       @NotBlank @Pattern(regexp = "0[0-9]{9}") String phone,
                                       @Size(max = 1000) String address) {
        public UpdateProfileRequest {
            fullName = fullName == null ? null : fullName.trim();
            phone = phone == null ? null : phone.trim();
            address = address == null ? null : address.trim();
        }
    }

    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 6, max = 72) String newPassword,
                                        @NotBlank @Size(min = 6, max = 72) String confirmPassword) {
    }
}
