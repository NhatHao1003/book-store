package com.bookstore.admin;

import com.bookstore.dto.AdminDtos.OrderStatusRequest;
import com.bookstore.dto.ApiDtos.CheckoutRequest;
import com.bookstore.entity.*;
import com.bookstore.exception.BusinessException;
import com.bookstore.repository.*;
import com.bookstore.service.OrderService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"spring.config.import=", "spring.datasource.url=jdbc:h2:mem:admin_orders;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=false", "app.payments.sepay.virtual-account="})
@ContextConfiguration(initializers=com.bookstore.CommerceApiTest.TestDatabaseGuard.class)
class AdminOrderApiTest {
    @Autowired
    OrderService service;

    @Autowired
    com.bookstore.service.CartService cartService;

    @Autowired
    BookRepository books;

    @Autowired
    CategoryRepository categories;

    @Autowired
    AccountRepository accounts;

    @Autowired
    PromotionRepository promotions;

    @Autowired com.bookstore.service.PromotionService promotionService;

    @Autowired
    OrderStatusHistoryRepository histories;

    @Autowired
    OrderRepository orders;

    int bookId;

    long orderId;

    long adminId;

    long buyerId;

    String promo;

    @BeforeEach
    void seed() {
        var c = new Category();
        c.setName("Order " + UUID.randomUUID());
        c.setSlug(UUID.randomUUID().toString());
        categories.save(c);
        var b = new Book();
        b.setTitle("Book");
        b.setCategory(c);
        b.setStatus("ACTIVE");
        b.setPrice(new BigDecimal("100000"));
        b.setOriginalPrice(b.getPrice());
        b.setStock(5);
        b.setCoverUrl("");
        b.setSlug("test-" + UUID.randomUUID());
        books.save(b);
        bookId = b.getId();
        var a = new Account();
        a.setFullName("Buyer");
        a.setEmail(UUID.randomUUID() + "@test.local");
        a.setPhone("0901234567");
        a.setRole("CUSTOMER");
        a.setStatus("ACTIVE");
        a.setPasswordHash("!test");
        accounts.save(a);
        buyerId = a.getId();
        var admin = new Account();
        admin.setFullName("Admin");
        admin.setEmail(UUID.randomUUID() + "@test.local");
        admin.setPhone("0901234567");
        admin.setRole("ADMIN");
        admin.setStatus("ACTIVE");
        admin.setPasswordHash("!test");
        accounts.save(admin);
        adminId = admin.getId();
        var p = new Promotion();
        p.setCode(("TEST-" + UUID.randomUUID()).toUpperCase(Locale.ROOT));
        p.setName("Test");
        p.setDiscountType("FIXED");
        p.setDiscountValue(new BigDecimal("10000"));
        p.setMinOrderValue(BigDecimal.ZERO);
        p.setUsageLimit(10);
        p.setStartAt(Instant.now().minusSeconds(60));
        p.setEndAt(Instant.now().plusSeconds(3600));
        p.setActive(true);
        promotions.save(p);
        promo = p.getCode();
        cartService.change(a.getId(), bookId, 2, true);
        orderId = service.place(a.getId(), UUID.randomUUID().toString(), new CheckoutRequest("Buyer", "0901234567", a.getEmail(),
                "123 Test Street, Test City", "", "COD", promo)).order().id();
    }

    @Test
    void disabledSepayRejectsNewOrders() {
        var order = orders.findById(orderId).orElseThrow();
        assertEquals(503, assertThrows(BusinessException.class, () -> service.place(buyerId,
                UUID.randomUUID().toString(), new CheckoutRequest(order.getReceiverName(), order.getReceiverPhone(),
                        order.getEmail(), order.getShippingAddress(), order.getNote(), "SEPAY", order.getPromotionCode()))).status);
    }

    @Test
    void unpaidSepayCannotBeConfirmed() {
        var order = orders.findById(orderId).orElseThrow();
        order.setPaymentMethod("SEPAY");
        orders.saveAndFlush(order);
        assertEquals(409, assertThrows(BusinessException.class, () -> service.transition(orderId, adminId,
                new OrderStatusRequest("PENDING", "CONFIRMED", null))).status);
    }

    @Test
    void unpaidSepayCancellationRestoresVoucherOnceAndPaidRemainsBlocked() {
        var order=orders.findById(orderId).orElseThrow(); order.setPaymentMethod("SEPAY"); orders.saveAndFlush(order);
        service.cancelUserOrder(orderId,buyerId,"Cancel unpaid");
        assertThrows(BusinessException.class,()->service.cancelUserOrder(orderId,buyerId,"Repeat"));
        assertEquals(0,promotions.findByCode(promo).orElseThrow().getUsedCount());
        assertEquals(5,books.findById(bookId).orElseThrow().getStock());
        cartService.change(buyerId,bookId,1,true);
        long paidId=service.place(buyerId,UUID.randomUUID().toString(),new CheckoutRequest("Buyer","0901234567",
                "buyer@test.local","123 Test Street","","COD",promo)).order().id();
        var paid=orders.findById(paidId).orElseThrow(); paid.setPaymentMethod("SEPAY"); paid.setPaymentStatus("PAID"); orders.saveAndFlush(paid);
        assertThrows(BusinessException.class,()->service.cancelUserOrder(paidId,buyerId,"Paid"));
        assertEquals(1,promotions.findByCode(promo).orElseThrow().getUsedCount());
    }

    @Test
    void requestKeyCannotChangePaymentMethod() {
        var order = orders.findById(orderId).orElseThrow();
        assertEquals(409, assertThrows(BusinessException.class, () -> service.place(buyerId, order.getRequestKey(),
                new CheckoutRequest(order.getReceiverName(), order.getReceiverPhone(), order.getEmail(), order.getShippingAddress(),
                        order.getNote(), "SEPAY", order.getPromotionCode()))).status);
    }

    @Test
    void concurrentCancellationRestoresOnce() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            Callable<Void> cancel = () -> {
                start.await();
                service.transition(orderId, adminId, new OrderStatusRequest("PENDING", "CANCELLED", "Khách yêu cầu"));
                return null;
            };
            var first = pool.submit(cancel);
            var second = pool.submit(cancel);
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(5, books.findById(bookId).orElseThrow().getStock());
        assertEquals(0, books.findById(bookId).orElseThrow().getSoldQuantity());
        assertEquals(0, promotions.findByCode(promo).orElseThrow().getUsedCount());
        assertEquals(1,
                histories.findAll().stream().filter(h -> h.getOrderId() == orderId && "CANCELLED".equals(h.getStatus())).count());
    }

    @Test
    void sepayCompletionKeepsOriginalCollectionTime() {
        var order = orders.findById(orderId).orElseThrow();
        order.setPaymentMethod("SEPAY");
        order.setPaymentStatus("PAID");
        order.setPaidAt(Instant.parse("2026-11-01T10:00:00Z"));
        orders.saveAndFlush(order);
        service.transition(orderId, adminId, new OrderStatusRequest("PENDING", "CONFIRMED", null));
        service.transition(orderId, adminId, new OrderStatusRequest("CONFIRMED", "SHIPPING", null));
        service.transition(orderId, adminId, new OrderStatusRequest("SHIPPING", "DELIVERED", null));
        var completed = orders.findById(orderId).orElseThrow();
        assertNotNull(completed.getCompletedAt());
        assertEquals(order.getPaidAt(), completed.getPaidAt());
    }

    @Test
    void deliveredOrderCannotBeChangedAndCodIsPaid() {
        assertThrows(BusinessException.class,
                () -> service.transition(orderId, adminId, new OrderStatusRequest("PENDING", "DELIVERED", null)));
        service.transition(orderId, adminId, new OrderStatusRequest("PENDING", "CONFIRMED", null));
        service.transition(orderId, adminId, new OrderStatusRequest("CONFIRMED", "SHIPPING", null));
        var done = service.transition(orderId, adminId, new OrderStatusRequest("SHIPPING", "DELIVERED", null));
        assertEquals("PAID", done.order().paymentStatus());
        var saved = orders.findById(orderId).orElseThrow();
        assertNotNull(saved.getCompletedAt());
        assertEquals(saved.getCompletedAt(), saved.getPaidAt());
        var delivery = histories.findByOrderIdOrderByChangedAtAscIdAsc(orderId).stream()
                .filter(h -> "DELIVERED".equals(h.getStatus())).findFirst().orElseThrow();
        assertEquals(delivery.getChangedAt(), saved.getCompletedAt());
        service.transition(orderId, adminId, new OrderStatusRequest("SHIPPING", "DELIVERED", null));
        assertEquals(saved.getCompletedAt(), orders.findById(orderId).orElseThrow().getCompletedAt());
        assertThrows(BusinessException.class, () -> service.transition(orderId, adminId,
                new OrderStatusRequest("DELIVERED", "CANCELLED", "Không được")));
    }

    @Test
    void invalidRestorationRollsBackEverything() {
        var p = promotions.findByCode(promo).orElseThrow();
        p.setUsedCount(0);
        promotions.save(p);
        assertThrows(BusinessException.class,
                () -> service.transition(orderId, adminId, new OrderStatusRequest("PENDING", "CANCELLED", "Hủy")));
        assertEquals("PENDING", service.adminDetail(orderId).order().status());
        assertEquals(3, books.findById(bookId).orElseThrow().getStock());
    }

    @Test
    void cancellationAndCheckoutUseSameBookThenPromotionLockOrder() throws Exception {
        cartService.change(buyerId, bookId, 1, true);
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var cancellation = pool.submit(() -> {
                start.await();
                service.transition(orderId, adminId, new OrderStatusRequest("PENDING", "CANCELLED", "Hủy"));
                return null;
            });
            var checkout = pool.submit(() -> {
                start.await();
                service.place(buyerId, UUID.randomUUID().toString(),
                        new CheckoutRequest("Buyer", "0901234567", "buyer@example.test", "123 Test Street, Test City",
                                "", "COD", promo));
                return null;
            });
            start.countDown();
            cancellation.get(15, TimeUnit.SECONDS);
            checkout.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(4, books.findById(bookId).orElseThrow().getStock());
        assertEquals(1, books.findById(bookId).orElseThrow().getSoldQuantity());
        assertEquals(1, promotions.findByCode(promo).orElseThrow().getUsedCount());
    }

    @Test
    void historicalDeliveredOrderIsReadOnly() {
        var order = orders.findById(orderId).orElseThrow();
        order.setStatus("DELIVERED");
        order.setPaymentStatus("PAID");
        orders.save(order);
        var history = new OrderStatusHistory();
        history.setOrderId(orderId);
        history.setStatus("DELIVERED");
        history.setChangedAt(Instant.now());
        histories.save(history);
        assertTrue(service.adminDetail(orderId).history().stream().anyMatch(h -> h.changedBy() == null));
        assertThrows(BusinessException.class,
                () -> service.transition(orderId, adminId, new OrderStatusRequest("DELIVERED", "CANCELLED", "Hủy")));
    }

    @Test
    void concurrentLastVoucherUseAllowsOneOrder() throws Exception {
        var p=promotions.findByCode(promo).orElseThrow(); p.setUsageLimit(2); promotions.saveAndFlush(p);
        var other=new Account(); other.setFullName("Other"); other.setEmail(UUID.randomUUID()+"@test.local");
        other.setPhone("0901234567"); other.setRole("CUSTOMER"); other.setStatus("ACTIVE"); other.setPasswordHash("!test"); accounts.saveAndFlush(other);
        cartService.change(buyerId,bookId,1,true); cartService.change(other.getId(),bookId,1,true);
        long before=orders.count();
        var pool=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1);
        try {
            java.util.function.Function<Long,Callable<Boolean>> attempt=id->()-> {
                start.await();
                try { service.place(id,UUID.randomUUID().toString(),new CheckoutRequest("Buyer","0901234567","buyer@test.local","123 Test Street","","COD",promo)); return true; }
                catch(BusinessException e) { assertEquals("INVALID_PROMOTION",e.code); return false; }
            };
            var first=pool.submit(attempt.apply(buyerId)); var second=pool.submit(attempt.apply(other.getId())); start.countDown();
            assertNotEquals(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
        } finally { pool.shutdownNow(); }
        assertEquals(before+1,orders.count()); assertEquals(2,promotions.findByCode(promo).orElseThrow().getUsedCount());
        assertEquals(2,books.findById(bookId).orElseThrow().getStock());
    }

    @Test
    void failedPlacementDoesNotConsumeVoucher() {
        var p=promotions.findByCode(promo).orElseThrow(); p.setActive(false); promotions.saveAndFlush(p);
        cartService.change(buyerId,bookId,1,true); long before=orders.count();
        assertThrows(BusinessException.class,()->service.place(buyerId,UUID.randomUUID().toString(),
                new CheckoutRequest("Buyer","0901234567","buyer@test.local","123 Test Street","","COD",promo)));
        assertEquals(before,orders.count()); assertEquals(1,promotions.findByCode(promo).orElseThrow().getUsedCount());
        assertEquals(3,books.findById(bookId).orElseThrow().getStock()); assertEquals(1,cartService.get(buyerId).count());
    }

    @Test
    void adminEditDuringPlacementPreservesUsedCountAndOrderSnapshot() throws Exception {
        var p=promotions.findByCode(promo).orElseThrow(); p.setDiscountType("PERCENT");
        p.setDiscountValue(BigDecimal.TEN); p.setMaxDiscountAmount(new BigDecimal("50000")); promotions.saveAndFlush(p);
        var snapshot=orders.findById(orderId).orElseThrow().getTotal();
        cartService.change(buyerId,bookId,1,true);
        var pool=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1);
        try {
            long id=p.getId();
            var edit=pool.submit(()-> { start.await(); return promotionService.update(id,
                    new com.bookstore.dto.AdminDtos.PromotionUpdateRequest("Edited",new BigDecimal("20"),BigDecimal.ZERO,new BigDecimal("50000"),10,
                            Instant.now().minusSeconds(60),Instant.now().plusSeconds(3600),true)); });
            var checkout=pool.submit(()-> { start.await(); return service.place(buyerId,UUID.randomUUID().toString(),
                    new CheckoutRequest("Buyer","0901234567","buyer@test.local","123 Test Street","","COD",promo)); });
            start.countDown(); edit.get(15,TimeUnit.SECONDS); checkout.get(15,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        assertEquals(2,promotions.findByCode(promo).orElseThrow().getUsedCount());
        assertEquals(snapshot,orders.findById(orderId).orElseThrow().getTotal());
        long id=p.getId();
        assertEquals(409,assertThrows(BusinessException.class,()->promotionService.update(id,
                new com.bookstore.dto.AdminDtos.PromotionUpdateRequest("Edited",BigDecimal.TEN,BigDecimal.ZERO,new BigDecimal("50000"),1,
                        p.getStartAt(),p.getEndAt(),true))).status);
    }
}
