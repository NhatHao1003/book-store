package com.bookstore;

import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.bookstore.security.JwtService;
import com.bookstore.service.CartService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=","spring.datasource.url=jdbc:h2:mem:promotion_available;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop","app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=","ADMIN_PASSWORD=","app.search.semantic.enabled=false","app.ai.chat.enabled=false","app.payments.sepay.enabled=false"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=CommerceApiTest.TestDatabaseGuard.class)
class PromotionApiTest {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired AccountRepository accounts;
    @Autowired BookRepository books;
    @Autowired CategoryRepository categories;
    @Autowired PromotionRepository promotions;
    @Autowired CartRepository carts;
    @Autowired CartService cart;
    long buyer;
    int book;
    String token;

    @BeforeEach void seed() {
        promotions.deleteAll();
        var c=new Category(); c.setName("Available "+UUID.randomUUID()); c.setSlug(UUID.randomUUID().toString()); categories.save(c);
        var b=new Book(); b.setCategory(c); b.setTitle("Voucher book"); b.setPrice(new BigDecimal("150000")); b.setOriginalPrice(b.getPrice());
        b.setStock(10); b.setStatus("ACTIVE"); b.setCoverUrl(""); book=books.save(b).getId();
        buyer=account(); token=jwt.issue(buyer,0);
    }
    long account() {
        var a=new Account(); a.setFullName("Buyer"); a.setEmail(UUID.randomUUID()+"@example.test");
        a.setPhone("0901234567"); a.setPasswordHash("!test"); a.setRole("CUSTOMER"); a.setStatus("ACTIVE"); return accounts.save(a).getId();
    }
    Promotion promotion(String code,int min) {
        var p=new Promotion(); p.setCode(code); p.setName(code); p.setDiscountType("PERCENT"); p.setDiscountValue(BigDecimal.TEN);
        p.setMinOrderValue(BigDecimal.valueOf(min)); p.setMaxDiscountAmount(new BigDecimal("50000"));
        p.setActive(true); p.setStartAt(Instant.now().minusSeconds(60)); p.setEndAt(Instant.now().plusSeconds(600)); p.setUsageLimit(10);
        return promotions.saveAndFlush(p);
    }
    @Test void availableUsesServerCartAndDoesNotWriteExpiredSelection() throws Exception {
        var p=promotion("AVAILABLE",200000); cart.change(buyer,book,1,true);
        var expired=promotion("EXPIRED",0); expired.setEndAt(Instant.now().minusSeconds(1)); promotions.saveAndFlush(expired);
        var saved=carts.findByAccountId(buyer).orElseThrow(); saved.setPromotionCode(expired.getCode()); carts.saveAndFlush(saved);
        mvc.perform(get("/api/promotions/available?subtotal=999999&accountId=999").header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].eligible").value(false))
                .andExpect(jsonPath("$[0].missingAmount").value(50000)).andExpect(jsonPath("$[0].discountAmount").value(0));
        assertEquals(expired.getCode(),carts.findByAccountId(buyer).orElseThrow().getPromotionCode());
        assertEquals(0,promotions.findById(p.getId()).orElseThrow().getUsedCount());
        mvc.perform(get("/api/promotions/available").header("Authorization","Bearer "+jwt.issue(account(),0)))
                .andExpect(jsonPath("$[0].reasonCode").value("EMPTY_CART"));
        var b=books.findById(book).orElseThrow(); b.setPrice(new BigDecimal("250000")); books.saveAndFlush(b);
        mvc.perform(get("/api/promotions/available").header("Authorization","Bearer "+token))
                .andExpect(jsonPath("$[0].eligible").value(true)).andExpect(jsonPath("$[0].discountAmount").value(25000));
        assertEquals(1,cart.get(buyer).count());
    }
    @Test void filtersAndSortsButIncludesExhaustedAndProtectsRoles() throws Exception {
        cart.change(buyer,book,1,true);
        var exhausted=promotion("EXHAUSTED",0); exhausted.setUsedCount(10); exhausted.setEndAt(Instant.now().plusSeconds(100)); promotions.saveAndFlush(exhausted);
        var last=promotion("LAST",0); last.setEndAt(Instant.now().plusSeconds(500)); promotions.saveAndFlush(last);
        var first=promotion("FIRST",0); first.setEndAt(Instant.now().plusSeconds(200)); promotions.saveAndFlush(first);
        var off=promotion("OFF",0); off.setActive(false); promotions.saveAndFlush(off);
        var future=promotion("FUTURE",0); future.setStartAt(Instant.now().plusSeconds(100)); promotions.saveAndFlush(future);
        var expired=promotion("PAST",0); expired.setEndAt(Instant.now().minusSeconds(1)); promotions.saveAndFlush(expired);
        mvc.perform(get("/api/promotions/available").header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].code").value("FIRST")).andExpect(jsonPath("$[1].code").value("LAST"))
                .andExpect(jsonPath("$[2].reasonCode").value("USAGE_LIMIT_REACHED"));
        mvc.perform(get("/api/promotions/available")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/promotions/available").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
    }
    @Test void failedReplacementKeepsPreviousAndEmptyCartCannotApply() throws Exception {
        var a=promotion("PREVIOUS",0); var b=promotion("REPLACE",200000);
        cart.change(buyer,book,1,true); cart.apply(buyer,a.getCode());
        assertThrows(com.bookstore.exception.BusinessException.class,()->cart.apply(buyer,b.getCode()));
        assertEquals(a.getCode(),carts.findByAccountId(buyer).orElseThrow().getPromotionCode());
        cart.change(buyer,book,2,false); assertEquals(b.getCode(),cart.apply(buyer,b.getCode()).cart().promotionCode());
        assertEquals(0,promotions.findById(b.getId()).orElseThrow().getUsedCount());
        cart.remove(buyer,book);
        assertThrows(com.bookstore.exception.BusinessException.class,()->cart.apply(buyer,a.getCode()));
    }
}
