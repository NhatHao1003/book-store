package com.bookstore.service;

import com.bookstore.entity.Promotion;
import com.bookstore.repository.PromotionRepository;
import com.bookstore.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.math.*;
import java.time.Instant;
import java.util.Locale;

@Service
public class PromotionService {
    private final PromotionRepository repository;

    public PromotionService(PromotionRepository r) {
        repository = r;
    }

    public String normalize(String code) {
        return code == null || code.isBlank() ? null : code.trim().toUpperCase(Locale.ROOT);
    }

    public Promotion find(String code, boolean lock) {
        return (lock ? repository.lockByCode(normalize(code)) : repository.findByCode(normalize(code))).orElseThrow(
                () -> new BusinessException(400, "INVALID_PROMOTION", "Mã giảm giá không tồn tại."));
    }

    public BigDecimal discount(Promotion p, BigDecimal subtotal) {
        Instant now = Instant.now();
        if (!p.active || now.isBefore(p.startAt) || !now.isBefore(p.endAt) || p.usedCount >= p.usageLimit)
            throw new BusinessException(400, "INVALID_PROMOTION", "Mã giảm giá đã hết hạn hoặc hết lượt dùng.");
        if (subtotal.compareTo(p.minOrderValue) < 0)
            throw new BusinessException(400, "PROMOTION_MINIMUM", "Đơn hàng chưa đạt giá trị tối thiểu để áp dụng mã.");
        BigDecimal amount = "PERCENT".equals(p.discountType) ? subtotal.multiply(p.discountValue)
                .divide(new BigDecimal("100"), 0, RoundingMode.DOWN) : p.discountValue;
        if (p.maxDiscountAmount != null)
            amount = amount.min(p.maxDiscountAmount);
        return amount.min(subtotal).max(BigDecimal.ZERO);
    }
}
