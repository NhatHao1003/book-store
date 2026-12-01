package com.bookstore.admin;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.Cart;
import com.bookstore.entity.Order;
import com.bookstore.entity.Promotion;
import com.bookstore.repository.CartRepository;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.PromotionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=","spring.datasource.url=jdbc:h2:mem:admin_promotions;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop","app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=","ADMIN_PASSWORD=","app.search.semantic.enabled=false","app.ai.chat.enabled=false","app.payments.sepay.enabled=false"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=CommerceApiTest.TestDatabaseGuard.class)
class AdminPromotionApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PromotionRepository promotions;
    @Autowired OrderRepository orders;
    @Autowired CartRepository carts;

    ObjectNode body() {
        var r=json.createObjectNode();
        r.put("code"," p_"+UUID.randomUUID()+" "); r.put("name"," Voucher "); r.put("discountValue",10);
        r.put("minOrderValue",200000); r.put("maxDiscountAmount",50000); r.put("usageLimit",10);
        r.put("startAt",Instant.now().minusSeconds(60).toString()); r.put("endAt",Instant.now().plusSeconds(600).toString());
        r.put("active",true); return r;
    }
    long create(ObjectNode r) throws Exception {
        return json.readTree(mvc.perform(post("/api/admin/promotions").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(r.toString()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.discountType").value("PERCENT"))
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    @Test void createsNormalizesAndPreservesImmutableFields() throws Exception {
        var r=body(); long id=create(r); var p=promotions.findById(id).orElseThrow();
        assertEquals(r.get("code").asText().trim().toUpperCase(Locale.ROOT),p.getCode()); assertEquals("Voucher",p.getName());
        mvc.perform(post("/api/admin/promotions").with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                .contentType("application/json").content(r.toString())).andExpect(status().isConflict());
        p.setUsedCount(3); promotions.saveAndFlush(p); r.put("code","CHANGED"); r.put("usedCount",0); r.put("discountType","FIXED");
        mvc.perform(put("/api/admin/promotions/"+id).with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                .contentType("application/json").content(r.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.usedCount").value(3));
        assertEquals(p.getCode(),promotions.findById(id).orElseThrow().getCode());
        for(String cap:List.of("null","0","1.5")) {
            var invalid=r.deepCopy(); invalid.set("maxDiscountAmount",json.readTree(cap));
            mvc.perform(put("/api/admin/promotions/"+id).with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                    .contentType("application/json").content(invalid.toString())).andExpect(status().isBadRequest());
        }
        r.put("usageLimit",2);
        mvc.perform(put("/api/admin/promotions/"+id).with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                .contentType("application/json").content(r.toString())).andExpect(status().isConflict());
        p=promotions.findById(id).orElseThrow(); p.setDiscountType("FIXED"); promotions.saveAndFlush(p);
        r.put("usageLimit",10);
        mvc.perform(put("/api/admin/promotions/"+id).with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                .contentType("application/json").content(r.toString())).andExpect(status().isConflict());
        mvc.perform(put("/api/admin/promotions/"+id+"/status").with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                .contentType("application/json").content("{\"active\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISABLED"));
    }
    @Test void validatesMoneyPercentRequiredFieldsTimeAndRoles() throws Exception {
        for(var entry:Map.of("discountValue",List.of("0","100.01","1.001"),"maxDiscountAmount",List.of("null","0","1.5"),
                "minOrderValue",List.of("-1","1.5"),"usageLimit",List.of("null","0","2.5"),"active",List.of("null")).entrySet()) {
            for(String value:entry.getValue()) {
                var r=body(); r.set(entry.getKey(),json.readTree(value));
                mvc.perform(post("/api/admin/promotions").with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                        .contentType("application/json").content(r.toString())).andExpect(status().isBadRequest());
            }
        }
        for(String field:List.of("code","name","discountValue","minOrderValue","maxDiscountAmount","usageLimit","startAt","endAt","active")) {
            var r=body(); r.remove(field);
            mvc.perform(post("/api/admin/promotions").with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                    .contentType("application/json").content(r.toString())).andExpect(status().isBadRequest());
        }
        var r=body(); r.set("endAt",r.get("startAt"));
        mvc.perform(post("/api/admin/promotions").with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                .contentType("application/json").content(r.toString())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/promotions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/promotions").with(user("buyer").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/promotions?size=101").with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
    }
    @Test void filtersEveryComputedStatus() throws Exception {
        String marker="FILTER_"+UUID.randomUUID();
        for(String state:List.of("DISABLED","UPCOMING","EXPIRED","EXHAUSTED","ACTIVE")) {
            var r=body(); r.put("name",marker); long id=create(r); var p=promotions.findById(id).orElseThrow();
            switch(state) {
                case "DISABLED" -> { p.setActive(false); p.setStartAt(Instant.now().plusSeconds(100)); p.setUsedCount(10); }
                case "UPCOMING" -> { p.setStartAt(Instant.now().plusSeconds(100)); p.setUsedCount(10); }
                case "EXPIRED" -> { p.setEndAt(Instant.now().minusSeconds(1)); p.setUsedCount(10); }
                case "EXHAUSTED" -> p.setUsedCount(10);
            }
            promotions.saveAndFlush(p);
        }
        for(String state:List.of("DISABLED","UPCOMING","EXPIRED","EXHAUSTED","ACTIVE"))
            mvc.perform(get("/api/admin/promotions").param("q",marker).param("status",state).with(user("admin").roles("ADMIN")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].status").value(state));
    }
    @Test void requiresTimestampStringsWithOffsetAndAcceptsVietnamOffset() throws Exception {
        for(String value:List.of("1234567890","\"2026-12-01T09:00:00\"")) {
            var r=body(); r.set("startAt",json.readTree(value));
            mvc.perform(post("/api/admin/promotions").with(user("admin").roles("ADMIN")).header("X-Requested-With","XMLHttpRequest")
                    .contentType("application/json").content(r.toString())).andExpect(status().isBadRequest());
        }
        var r=body(); r.put("startAt","2026-12-01T09:00:00+07:00"); r.put("endAt","2026-12-02T09:00:00+07:00");
        long id=create(r); assertEquals(Instant.parse("2026-12-01T02:00:00Z"),promotions.findById(id).orElseThrow().getStartAt());
    }

    @Test void deletesUnusedPromotionsIncludingExpiredAndFixedAndEnforcesAuth() throws Exception {
        long activeId = create(body());
        long expiredId = create(body());
        var expired = promotions.findById(expiredId).orElseThrow();
        expired.setEndAt(Instant.now().minusSeconds(10));
        promotions.saveAndFlush(expired);

        long fixedId = create(body());
        var fixed = promotions.findById(fixedId).orElseThrow();
        fixed.setDiscountType("FIXED");
        promotions.saveAndFlush(fixed);

        mvc.perform(delete("/api/admin/promotions/" + activeId).header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/admin/promotions/" + activeId).with(user("buyer").roles("CUSTOMER"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isForbidden());

        for (long id : List.of(activeId, expiredId, fixedId)) {
            mvc.perform(delete("/api/admin/promotions/" + id).with(user("admin").roles("ADMIN"))
                    .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isNoContent());
            assertFalse(promotions.existsById(id));
            mvc.perform(delete("/api/admin/promotions/" + id).with(user("admin").roles("ADMIN"))
                    .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PROMOTION_NOT_FOUND"));
        }
    }

    @Test void rejectsDeletingPromotionsLinkedToOrdersCartsOrUsedCount() throws Exception {
        long usedOnlyId = create(body());
        var usedOnly = promotions.findById(usedOnlyId).orElseThrow();
        usedOnly.setUsedCount(1);
        promotions.saveAndFlush(usedOnly);
        mvc.perform(delete("/api/admin/promotions/" + usedOnlyId).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROMOTION_IN_USE"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("đã ghi nhận lượt sử dụng")));

        long cartOnlyId = create(body());
        var cartPromo = promotions.findById(cartOnlyId).orElseThrow();
        var cart = new Cart();
        cart.setAccountId(9001L);
        cart.setPromotionCode(cartPromo.getCode());
        carts.saveAndFlush(cart);
        mvc.perform(delete("/api/admin/promotions/" + cartOnlyId).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROMOTION_IN_USE"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("giỏ hàng")));
        assertTrue(carts.existsByPromotionCode(cartPromo.getCode()));

        long cancelledOrderId = create(body());
        var orderPromo = promotions.findById(cancelledOrderId).orElseThrow();
        var order = new Order();
        order.setCode("ORD-" + UUID.randomUUID().toString().substring(0, 8));
        order.setAccountId(9002L);
        order.setRequestKey(UUID.randomUUID().toString());
        order.setReceiverName("Buyer");
        order.setReceiverPhone("0901234567");
        order.setEmail("buyer@example.test");
        order.setShippingAddress("Address");
        order.setSubtotal(BigDecimal.TEN);
        order.setDiscountAmount(BigDecimal.ONE);
        order.setShippingFee(BigDecimal.ZERO);
        order.setTotal(BigDecimal.TEN);
        order.setPromotionCode(orderPromo.getCode());
        order.setStatus("CANCELLED");
        order.setPaymentMethod("COD");
        order.setPaymentStatus("UNPAID");
        order.setCreatedAt(Instant.now());
        orders.saveAndFlush(order);

        mvc.perform(delete("/api/admin/promotions/" + cancelledOrderId).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROMOTION_IN_USE"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("đơn hàng")));

        orderPromo.setUsedCount(2);
        promotions.saveAndFlush(orderPromo);
        var cart2 = new Cart();
        cart2.setAccountId(9003L);
        cart2.setPromotionCode(orderPromo.getCode());
        carts.saveAndFlush(cart2);
        mvc.perform(delete("/api/admin/promotions/" + cancelledOrderId).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROMOTION_IN_USE"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("đơn hàng"),
                        org.hamcrest.Matchers.containsString("giỏ hàng"),
                        org.hamcrest.Matchers.containsString("đã ghi nhận lượt sử dụng"))));
        assertTrue(orders.existsById(order.getId()));
    }
}
