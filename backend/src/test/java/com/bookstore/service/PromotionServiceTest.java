package com.bookstore.service;

import com.bookstore.entity.Promotion;
import com.bookstore.repository.CartRepository;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.PromotionRepository;
import com.bookstore.exception.BusinessException;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class PromotionServiceTest {
    @Test
    void evaluateAtBoundaryAndCapAndLegacyFixed() {
        var service = new PromotionService(mock(PromotionRepository.class), mock(OrderRepository.class), mock(CartRepository.class));
        var now = Instant.parse("2026-11-27T00:00:00Z");
        var p = new Promotion();
        p.setActive(true); p.setStartAt(now); p.setEndAt(now.plusSeconds(60)); p.setUsageLimit(10);
        p.setDiscountType("PERCENT"); p.setDiscountValue(new BigDecimal("10"));
        p.setMinOrderValue(new BigDecimal("200000")); p.setMaxDiscountAmount(new BigDecimal("50000"));
        assertEquals(new BigDecimal("20000"),service.evaluate(p,new BigDecimal("200009"),true,now).discountAmount());
        assertEquals(new BigDecimal("50000"),service.evaluate(p,new BigDecimal("600000"),true,now).discountAmount());
        var missing=service.evaluate(p,new BigDecimal("199999"),true,now);
        assertEquals("MIN_ORDER_NOT_MET",missing.reasonCode()); assertEquals(BigDecimal.ONE,missing.missingAmount());
        assertEquals("EMPTY_CART",service.evaluate(p,BigDecimal.ZERO,false,now).reasonCode());
        assertEquals("EXPIRED",service.evaluate(p,new BigDecimal("200000"),true,p.getEndAt()).reasonCode());
        p.setDiscountValue(new BigDecimal("100")); p.setMaxDiscountAmount(new BigDecimal("999999"));
        assertEquals(new BigDecimal("200000"),service.evaluate(p,new BigDecimal("200000"),true,now).discountAmount());
        p.setMinOrderValue(BigDecimal.ZERO);
        assertEquals("EMPTY_CART",service.evaluate(p,BigDecimal.ZERO,false,now).reasonCode());
        p.setDiscountType("FIXED"); p.setDiscountValue(new BigDecimal("50000")); p.setMaxDiscountAmount(null); p.setMinOrderValue(new BigDecimal("10000"));
        assertEquals(new BigDecimal("10000"),service.evaluate(p,new BigDecimal("10000"),true,now).discountAmount());
        assertEquals(new BigDecimal("50000"),service.evaluate(p,new BigDecimal("60000"),true,now).discountAmount());
        assertEquals("MIN_ORDER_NOT_MET",service.evaluate(p,new BigDecimal("9999"),true,now).reasonCode());
    }
    @Test
    void capsDiscountAndRejectsExpiredOrExhaustedPromotion() {
        var service = new PromotionService(mock(PromotionRepository.class), mock(OrderRepository.class), mock(CartRepository.class));
        var p = new Promotion();
        p.setActive(true);
        p.setStartAt(Instant.now().minusSeconds(60));
        p.setEndAt(Instant.now().plusSeconds(60));
        p.setUsageLimit(1);
        p.setDiscountType("PERCENT");
        p.setDiscountValue(new BigDecimal("10"));
        p.setMinOrderValue(new BigDecimal("150000"));
        p.setMaxDiscountAmount(new BigDecimal("30000"));
        assertEquals(0, new BigDecimal("30000").compareTo(service.discount(p, new BigDecimal("500000"))));
        assertThrows(BusinessException.class, () -> service.discount(p, new BigDecimal("100000")));
        p.setUsedCount(1);
        assertThrows(BusinessException.class, () -> service.discount(p, new BigDecimal("500000")));
        p.setUsedCount(0);
        p.setEndAt(Instant.now().minusSeconds(1));
        assertThrows(BusinessException.class, () -> service.discount(p, new BigDecimal("500000")));
    }
}
