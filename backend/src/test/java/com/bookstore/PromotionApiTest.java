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
        var c=new Category(); c.name="Available "+UUID.randomUUID(); c.slug=UUID.randomUUID().toString(); categories.save(c);
        var b=new Book(); b.category=c; b.title="Voucher book"; b.price=new BigDecimal("150000"); b.originalPrice=b.price;
        b.stock=10; b.status="ACTIVE"; b.coverUrl=""; book=books.save(b).id;
        buyer=account(); token=jwt.issue(buyer,0);
    }
    long account() {
        var a=new Account(); a.fullName="Buyer"; a.email=UUID.randomUUID()+"@example.test";
        a.passwordHash="!test"; a.role="CUSTOMER"; a.status="ACTIVE"; return accounts.save(a).id;
    }
    Promotion promotion(String code,int min) {
        var p=new Promotion(); p.code=code; p.name=code; p.discountType="PERCENT"; p.discountValue=BigDecimal.TEN;
        p.minOrderValue=BigDecimal.valueOf(min); p.maxDiscountAmount=new BigDecimal("50000");
        p.active=true; p.startAt=Instant.now().minusSeconds(60); p.endAt=Instant.now().plusSeconds(600); p.usageLimit=10;
        return promotions.saveAndFlush(p);
    }
    @Test void availableUsesServerCartAndDoesNotWriteExpiredSelection() throws Exception {
        var p=promotion("AVAILABLE",200000); cart.change(buyer,book,1,true);
        var expired=promotion("EXPIRED",0); expired.endAt=Instant.now().minusSeconds(1); promotions.saveAndFlush(expired);
        var saved=carts.findByAccountId(buyer).orElseThrow(); saved.promotionCode=expired.code; carts.saveAndFlush(saved);
        mvc.perform(get("/api/promotions/available?subtotal=999999&accountId=999").header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].eligible").value(false))
                .andExpect(jsonPath("$[0].missingAmount").value(50000)).andExpect(jsonPath("$[0].discountAmount").value(0));
        assertEquals(expired.code,carts.findByAccountId(buyer).orElseThrow().promotionCode);
        assertEquals(0,promotions.findById(p.id).orElseThrow().usedCount);
        mvc.perform(get("/api/promotions/available").header("Authorization","Bearer "+jwt.issue(account(),0)))
                .andExpect(jsonPath("$[0].reasonCode").value("EMPTY_CART"));
        var b=books.findById(book).orElseThrow(); b.price=new BigDecimal("250000"); books.saveAndFlush(b);
        mvc.perform(get("/api/promotions/available").header("Authorization","Bearer "+token))
                .andExpect(jsonPath("$[0].eligible").value(true)).andExpect(jsonPath("$[0].discountAmount").value(25000));
        assertEquals(1,cart.get(buyer).count());
    }
    @Test void filtersAndSortsButIncludesExhaustedAndProtectsRoles() throws Exception {
        cart.change(buyer,book,1,true);
        var exhausted=promotion("EXHAUSTED",0); exhausted.usedCount=10; exhausted.endAt=Instant.now().plusSeconds(100); promotions.saveAndFlush(exhausted);
        var last=promotion("LAST",0); last.endAt=Instant.now().plusSeconds(500); promotions.saveAndFlush(last);
        var first=promotion("FIRST",0); first.endAt=Instant.now().plusSeconds(200); promotions.saveAndFlush(first);
        var off=promotion("OFF",0); off.active=false; promotions.saveAndFlush(off);
        var future=promotion("FUTURE",0); future.startAt=Instant.now().plusSeconds(100); promotions.saveAndFlush(future);
        var expired=promotion("PAST",0); expired.endAt=Instant.now().minusSeconds(1); promotions.saveAndFlush(expired);
        mvc.perform(get("/api/promotions/available").header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].code").value("FIRST")).andExpect(jsonPath("$[1].code").value("LAST"))
                .andExpect(jsonPath("$[2].reasonCode").value("USAGE_LIMIT_REACHED"));
        mvc.perform(get("/api/promotions/available")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/promotions/available").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
    }
    @Test void failedReplacementKeepsPreviousAndEmptyCartCannotApply() throws Exception {
        var a=promotion("PREVIOUS",0); var b=promotion("REPLACE",200000);
        cart.change(buyer,book,1,true); cart.apply(buyer,a.code);
        assertThrows(com.bookstore.exception.BusinessException.class,()->cart.apply(buyer,b.code));
        assertEquals(a.code,carts.findByAccountId(buyer).orElseThrow().promotionCode);
        cart.change(buyer,book,2,false); assertEquals(b.code,cart.apply(buyer,b.code).cart().promotionCode());
        assertEquals(0,promotions.findById(b.id).orElseThrow().usedCount);
        cart.remove(buyer,book);
        assertThrows(com.bookstore.exception.BusinessException.class,()->cart.apply(buyer,a.code));
    }
}
