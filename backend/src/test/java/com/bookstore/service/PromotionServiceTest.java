package com.bookstore.service;

import com.bookstore.entity.Promotion;
import com.bookstore.repository.PromotionRepository;
import com.bookstore.exception.BusinessException;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class PromotionServiceTest {
    @Test
    void capsDiscountAndRejectsExpiredOrExhaustedPromotion() {
        var service = new PromotionService(mock(PromotionRepository.class));
        var p = new Promotion();
        p.active = true;
        p.startAt = Instant.now().minusSeconds(60);
        p.endAt = Instant.now().plusSeconds(60);
        p.usageLimit = 1;
        p.discountType = "PERCENT";
        p.discountValue = new BigDecimal("10");
        p.minOrderValue = new BigDecimal("150000");
        p.maxDiscountAmount = new BigDecimal("30000");
        assertEquals(0, new BigDecimal("30000").compareTo(service.discount(p, new BigDecimal("500000"))));
        assertThrows(BusinessException.class, () -> service.discount(p, new BigDecimal("100000")));
        p.usedCount = 1;
        assertThrows(BusinessException.class, () -> service.discount(p, new BigDecimal("500000")));
        p.usedCount = 0;
        p.endAt = Instant.now().minusSeconds(1);
        assertThrows(BusinessException.class, () -> service.discount(p, new BigDecimal("500000")));
    }
}
