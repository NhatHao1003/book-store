package com.bookstore.admin;

import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.bookstore.security.JwtService;
import com.bookstore.tracking.ActivityEvent;
import com.bookstore.tracking.ActivityEventRepository;
import com.bookstore.tracking.ActivityEventType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=","spring.datasource.url=jdbc:h2:mem:admin_accounts;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop","app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=","ADMIN_PASSWORD=","app.search.semantic.enabled=false","app.ai.chat.enabled=false"})
@AutoConfigureMockMvc
class AdminAccountApiTest {
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired OrderRepository orders;
    @Autowired BookReviewRepository reviews;
    @Autowired CartRepository carts;
    @Autowired CartMergeReceiptRepository receipts;
    @Autowired OrderStatusHistoryRepository history;
    @Autowired ActivityEventRepository events;
    @Autowired JwtService jwt;
    Account account(String role) {
        var a=new Account(); a.setFullName("Customer"); a.setEmail(UUID.randomUUID()+"@example.test");
        a.setRole(role); a.setStatus("ACTIVE"); a.setPasswordHash("!disabled-test"); a.setPhone("0901234567");
        return accounts.save(a);
    }
    void setStatus(long id,String status) throws Exception {
        mvc.perform(put("/api/admin/accounts/"+id+"/status").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json")
                .content("{\"status\":\""+status+"\"}")).andExpect(status().isOk());
    }
    @Test void unblockingDoesNotRestoreOldJwt() throws Exception {
        var a=account("CUSTOMER"); String token=jwt.issue(a.getId(),a.getTokenVersion());
        setStatus(a.getId(),"BLOCKED"); setStatus(a.getId(),"BLOCKED");
        assertEquals(1,accounts.findById(a.getId()).orElseThrow().getTokenVersion());
        mvc.perform(get("/api/me").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
        setStatus(a.getId(),"ACTIVE");
        mvc.perform(get("/api/me").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    }
    @Test void refusesAdminTargetsAndNeverLeaksPassword() throws Exception {
        var a=account("ADMIN");
        mvc.perform(put("/api/admin/accounts/"+a.getId()+"/status").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/accounts").with(user("admin").roles("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].passwordHash").doesNotExist());
        mvc.perform(delete("/api/admin/accounts/" + a.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/accounts/" + a.getId())
                .with(authentication(new UsernamePasswordAuthenticationToken(a.getId(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isForbidden());
    }

    @Test void pendingVerificationCanBeListedButNeverActivatedByAdmin() throws Exception {
        var pending = account("CUSTOMER");
        pending.setStatus("PENDING_VERIFICATION");
        pending.setVerificationOtpHash("a".repeat(60));
        pending.setVerificationOtpExpiresAt(Instant.now().plusSeconds(60));
        accounts.saveAndFlush(pending);

        mvc.perform(get("/api/admin/accounts").param("status", "PENDING_VERIFICATION")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("PENDING_VERIFICATION"));
        mvc.perform(put("/api/admin/accounts/" + pending.getId() + "/status")
                        .with(user("admin").roles("ADMIN"))
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
        assertEquals("PENDING_VERIFICATION", accounts.findById(pending.getId()).orElseThrow().getStatus());
    }

    @Test void deletesUnusedCustomerAndInvalidatesOldJwt() throws Exception {
        var active = account("CUSTOMER");
        String token = jwt.issue(active.getId(), active.getTokenVersion());
        mvc.perform(delete("/api/admin/accounts/" + active.getId()).header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/admin/accounts/" + active.getId()).with(user("buyer").roles("CUSTOMER"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isForbidden());

        mvc.perform(delete("/api/admin/accounts/" + active.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isNoContent());
        assertFalse(accounts.existsById(active.getId()));
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/admin/accounts/" + active.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));

        var blocked = account("CUSTOMER");
        blocked.setStatus("BLOCKED");
        accounts.saveAndFlush(blocked);
        mvc.perform(delete("/api/admin/accounts/" + blocked.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isNoContent());
    }

    @Test void rejectsDeletingCustomerWithAnyRelatedGroup() throws Exception {
        var trackingOnly = account("CUSTOMER");
        var event = new ActivityEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setEventType(ActivityEventType.BOOK_VIEW);
        event.setVisitorId(UUID.randomUUID().toString());
        event.setAccountId(trackingOnly.getId());
        event.setCreatedAt(Instant.now());
        events.saveAndFlush(event);
        mvc.perform(delete("/api/admin/accounts/" + trackingOnly.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"))
                .andExpect(jsonPath("$.detail").value("Không thể xóa tài khoản vì còn lịch sử tương tác."));

        var emptyCartOnly = account("CUSTOMER");
        var cart = new Cart();
        cart.setAccountId(emptyCartOnly.getId());
        carts.saveAndFlush(cart);
        mvc.perform(delete("/api/admin/accounts/" + emptyCartOnly.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"))
                .andExpect(jsonPath("$.detail").value("Không thể xóa tài khoản vì còn dữ liệu liên quan: giỏ hàng."));

        var hiddenReviewOnly = account("CUSTOMER");
        var review = new BookReview();
        review.setBookId(1);
        review.setAccountId(hiddenReviewOnly.getId());
        review.setRating(4);
        review.setComment("Review ẩn");
        review.setStatus("HIDDEN");
        review.setCreatedAt(Instant.now());
        review.setUpdatedAt(Instant.now());
        reviews.saveAndFlush(review);
        mvc.perform(delete("/api/admin/accounts/" + hiddenReviewOnly.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"))
                .andExpect(jsonPath("$.detail").value("Không thể xóa tài khoản vì còn dữ liệu liên quan: đánh giá."));

        var receiptOnly = account("CUSTOMER");
        var receipt = new CartMergeReceipt();
        receipt.setMergeKey(UUID.randomUUID().toString());
        receipt.setAccountId(receiptOnly.getId());
        receipt.setRequestHash("hash");
        receipt.setResult("{\"mergedBookCount\":0,\"skippedItems\":[]}");
        receipt.setCreatedAt(Instant.now());
        receipts.saveAndFlush(receipt);
        mvc.perform(delete("/api/admin/accounts/" + receiptOnly.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"))
                .andExpect(jsonPath("$.detail").value("Không thể xóa tài khoản vì còn dữ liệu liên quan: lịch sử gộp giỏ."));

        var actorOnly = account("CUSTOMER");
        var hist = new OrderStatusHistory();
        hist.setOrderId(999L);
        hist.setStatus("CONFIRMED");
        hist.setChangedBy(actorOnly.getId());
        hist.setChangedAt(Instant.now());
        history.saveAndFlush(hist);
        mvc.perform(delete("/api/admin/accounts/" + actorOnly.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"))
                .andExpect(jsonPath("$.detail").value("Không thể xóa tài khoản vì còn dữ liệu liên quan: lịch sử đơn hàng."));

        var combined = account("CUSTOMER");
        var order = new Order();
        order.setCode("ORD-" + UUID.randomUUID().toString().substring(0, 8));
        order.setAccountId(combined.getId());
        order.setRequestKey(UUID.randomUUID().toString());
        order.setReceiverName("Buyer");
        order.setReceiverPhone("0901234567");
        order.setEmail(combined.getEmail());
        order.setShippingAddress("Addr");
        order.setSubtotal(BigDecimal.TEN);
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setShippingFee(BigDecimal.ZERO);
        order.setTotal(BigDecimal.TEN);
        order.setStatus("CANCELLED");
        order.setPaymentMethod("COD");
        order.setPaymentStatus("UNPAID");
        order.setCreatedAt(Instant.now());
        orders.saveAndFlush(order);
        var cart2 = new Cart();
        cart2.setAccountId(combined.getId());
        carts.saveAndFlush(cart2);
        mvc.perform(delete("/api/admin/accounts/" + combined.getId()).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("đơn hàng"),
                        org.hamcrest.Matchers.containsString("giỏ hàng"))));
        assertTrue(accounts.existsById(combined.getId()));
    }
}
