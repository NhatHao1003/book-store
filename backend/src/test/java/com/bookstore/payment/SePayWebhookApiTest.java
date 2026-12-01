package com.bookstore.payment;

import com.bookstore.CommerceApiTest.TestDatabaseGuard;
import com.bookstore.entity.Order;
import com.bookstore.entity.Account;
import com.bookstore.entity.Book;
import com.bookstore.entity.Category;
import com.bookstore.dto.ApiDtos.CheckoutRequest;
import com.bookstore.exception.BusinessException;
import com.bookstore.repository.AccountRepository;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CategoryRepository;
import com.bookstore.service.CartService;
import com.bookstore.service.OrderService;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.PaymentReceiptRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.List;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.config.import=",
        "spring.datasource.url=${SEPAY_TEST_DB_URL:jdbc:h2:mem:sepay_test;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${SEPAY_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${SEPAY_TEST_DB_USER:sa}", "spring.datasource.password=${SEPAY_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=true", "app.payments.sepay.webhook-api-key=test-webhook-key",
        "app.payments.sepay.virtual-account=",
        "app.payments.sepay.bank-code=VCB", "app.payments.sepay.gateway=Vietcombank",
        "app.payments.sepay.account-number=123456789", "app.payments.sepay.account-name=ECO BOOK"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = TestDatabaseGuard.class)
class SePayWebhookApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired OrderRepository orders;
    @Autowired PaymentReceiptRepository receipts;
    @Autowired SePayService service;
    @Autowired OrderService orderService;
    @Autowired CartService cartService;
    @Autowired AccountRepository accounts;
    @Autowired BookRepository books;
    @Autowired CategoryRepository categories;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired com.bookstore.repository.PromotionRepository promotions;
    @Autowired com.bookstore.service.PromotionService promotionService;
    Order order;

    @BeforeEach
    void seed() {
        order = new Order();
        order.setAccountId(7L);
        order.setCode(UUID.randomUUID().toString());
        order.setPaymentMethod("SEPAY");
        order.setPaymentStatus("UNPAID");
        order.setStatus("PENDING");
        order.setTotal(new BigDecimal("130000.00"));
        order.setCreatedAt(Instant.now());
        orders.saveAndFlush(order);
    }

    SePayDtos.WebhookRequest event(long id) {
        return new SePayDtos.WebhookRequest(id, "Vietcombank", "123456789", "ECO" + order.getId(), "payment", "in",
                new BigDecimal("130000"), "BANK-" + id, null);
    }

    @Test
    void fullyDiscountedSepayRollsBackVoucherStockAndCart() {
        var account=new Account(); account.setFullName("Buyer"); account.setEmail(UUID.randomUUID()+"@test.local");
        account.setPhone("0901234567"); account.setRole("CUSTOMER"); account.setStatus("ACTIVE"); account.setPasswordHash("!test"); accounts.saveAndFlush(account);
        var category=new Category(); category.setName("Zero total "+UUID.randomUUID()); category.setSlug(UUID.randomUUID().toString()); categories.saveAndFlush(category);
        var book=new Book(); book.setTitle("Free book"); book.setCategory(category); book.setStatus("ACTIVE"); book.setStock(2);
        book.setPrice(new BigDecimal("500000")); book.setOriginalPrice(book.getPrice()); book.setCoverUrl(""); books.saveAndFlush(book);
        var voucher=new com.bookstore.entity.Promotion(); voucher.setCode(("FREE_"+UUID.randomUUID()).toUpperCase(java.util.Locale.ROOT)); voucher.setName("Free");
        voucher.setDiscountType("PERCENT"); voucher.setDiscountValue(new BigDecimal("100")); voucher.setMinOrderValue(BigDecimal.ZERO);
        voucher.setMaxDiscountAmount(new BigDecimal("999999")); voucher.setUsageLimit(1); voucher.setActive(true);
        voucher.setStartAt(Instant.now().minusSeconds(60)); voucher.setEndAt(Instant.now().plusSeconds(600)); promotions.saveAndFlush(voucher);
        cartService.change(account.getId(),book.getId(),1,true); long before=orders.count();
        var request=new CheckoutRequest("Buyer","0901234567",account.getEmail(),"123 Test Street","","SEPAY",voucher.getCode());
        assertEquals("INVALID_PAYMENT_AMOUNT",assertThrows(BusinessException.class,()->orderService.place(account.getId(),UUID.randomUUID().toString(),request)).code);
        assertEquals(before,orders.count()); assertEquals(0,promotions.findById(voucher.getId()).orElseThrow().getUsedCount());
        assertEquals(2,books.findById(book.getId()).orElseThrow().getStock()); assertEquals(1,cartService.get(account.getId()).count());
    }

    @Test
    void createsSepayFromCartAndNeverDecreasesStockTwice() throws Exception {
        var account = new Account();
        account.setFullName("Buyer");
        account.setEmail(UUID.randomUUID() + "@example.test");
        account.setPhone("0901234567");
        account.setRole("CUSTOMER");
        account.setStatus("ACTIVE");
        account.setPasswordHash("!test");
        accounts.saveAndFlush(account);
        var category = new Category();
        category.setName("Payment test " + UUID.randomUUID());
        category.setSlug(UUID.randomUUID().toString());
        categories.saveAndFlush(category);
        var book = new Book();
        book.setTitle("Book");
        book.setSlug(UUID.randomUUID().toString());
        book.setCategory(category);
        book.setStatus("ACTIVE");
        book.setPrice(new BigDecimal("100000"));
        book.setOriginalPrice(book.getPrice());
        book.setStock(5);
        book.setCoverUrl("");
        books.saveAndFlush(book);
        var voucher=new com.bookstore.entity.Promotion();
        voucher.setCode(("SEPAY_"+UUID.randomUUID()).toUpperCase(java.util.Locale.ROOT)); voucher.setName("Payment voucher"); voucher.setDiscountType("PERCENT");
        voucher.setDiscountValue(BigDecimal.TEN); voucher.setMinOrderValue(BigDecimal.ZERO); voucher.setMaxDiscountAmount(new BigDecimal("50000"));
        voucher.setUsageLimit(10); voucher.setActive(true); voucher.setStartAt(Instant.now().minusSeconds(60)); voucher.setEndAt(Instant.now().plusSeconds(3600));
        promotions.saveAndFlush(voucher);
        cartService.change(account.getId(), book.getId(), 1, true);
        var request = new CheckoutRequest("Buyer", "0901234567", account.getEmail(),
                "123 Test Street", "", "SEPAY", voucher.getCode());
        String key = UUID.randomUUID().toString();
        var buyer = new UsernamePasswordAuthenticationToken(account.getId(), null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        mvc.perform(post("/api/orders?recoverOnly=true").with(authentication(buyer))
                .header("X-Requested-With", "XMLHttpRequest").header("Idempotency-Key", key)
                .contentType("application/json").content(json.writeValueAsString(request)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_RECONFIRM_REQUIRED"));
        assertEquals(5, books.findById(book.getId()).orElseThrow().getStock());
        var placed = orderService.place(account.getId(), key, request);
        assertEquals("SEPAY", placed.order().paymentMethod());
        assertEquals("UNPAID", placed.order().paymentStatus());
        assertEquals(1,promotions.findById(voucher.getId()).orElseThrow().getUsedCount());
        var originalInfo=service.transferInfo(placed.order().id(),account.getId());
        promotionService.update(voucher.getId(),new com.bookstore.dto.AdminDtos.PromotionUpdateRequest("Changed",new BigDecimal("90"),
                BigDecimal.ZERO,new BigDecimal("90000"),10,voucher.getStartAt(),voucher.getEndAt(),false));
        assertEquals(originalInfo,service.transferInfo(placed.order().id(),account.getId()));
        assertEquals(4, books.findById(book.getId()).orElseThrow().getStock());
        assertFalse(orderService.place(account.getId(), key, request).created());
        mvc.perform(post("/api/orders?recoverOnly=true").with(authentication(buyer))
                .header("X-Requested-With", "XMLHttpRequest").header("Idempotency-Key", key)
                .contentType("application/json").content(json.writeValueAsString(request)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(placed.order().id()));
        var info = service.transferInfo(placed.order().id(), account.getId());
        service.receive(new SePayDtos.WebhookRequest(1000000 + placed.order().id(), "Vietcombank", "123456789",
                info.transferContent(), "payment", "in", info.amount(), "BANK", null));
        service.receive(new SePayDtos.WebhookRequest(1000000 + placed.order().id(), "Vietcombank", "123456789",
                info.transferContent(), "payment", "in", info.amount(), "BANK", null));
        assertEquals("PAID", orders.findById(placed.order().id()).orElseThrow().getPaymentStatus());
        assertEquals(4, books.findById(book.getId()).orElseThrow().getStock());
        assertEquals(1,promotions.findById(voucher.getId()).orElseThrow().getUsedCount());
    }

    @Test
    void qrRequiresOwnerAndDoesNotExposeAnotherCustomersOrder() throws Exception {
        var buyer = new UsernamePasswordAuthenticationToken(7L, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        var stranger = new UsernamePasswordAuthenticationToken(8L, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        mvc.perform(get("/api/orders/" + order.getId() + "/sepay-payment").with(authentication(buyer)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.transferContent").value("ECO" + order.getId()));
        mvc.perform(get("/api/orders/" + order.getId() + "/sepay-payment").with(authentication(stranger)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/orders").with(authentication(buyer)).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rollbackKeepsOrderAndReceiptConsistent() {
        long before = receipts.count();
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager).execute(status -> {
            service.receive(event(order.getId()));
            throw new IllegalStateException("rollback test");
        }));
        assertEquals(before, receipts.count());
        assertEquals("UNPAID", orders.findById(order.getId()).orElseThrow().getPaymentStatus());
    }

    @Test
    void cancellationAndPaymentUseTheSameOrderLock() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var payment = pool.submit(() -> { start.await(); service.receive(event(order.getId())); return null; });
            var cancel = pool.submit(() -> {
                start.await();
                try { orderService.cancelUserOrder(order.getId(), 7L, "Customer cancelled"); }
                catch (BusinessException e) { assertEquals(409, e.status); }
                return null;
            });
            start.countDown();
            payment.get(15, TimeUnit.SECONDS);
            cancel.get(15, TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        var actual = orders.findById(order.getId()).orElseThrow();
        assertTrue(("PENDING".equals(actual.getStatus()) && "PAID".equals(actual.getPaymentStatus()))
                || ("CANCELLED".equals(actual.getStatus()) && "UNPAID".equals(actual.getPaymentStatus())));
    }

    @Test
    void requiresApiKeyButNotJwtOrAjax() throws Exception {
        String body = json.writeValueAsString(event(order.getId()));
        mvc.perform(post("/api/payments/sepay/ipn").contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey wrong")
                .contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey test-webhook-key")
                .contentType("application/json").content(body)).andExpect(status().isCreated())
                .andExpect(content().json("{\"success\":true}"));
        assertEquals("PAID", orders.findById(order.getId()).orElseThrow().getPaymentStatus());
        mvc.perform(post("/api/orders").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/payments/sepay/other").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsInvalidMoneyAndAcknowledgesProbeWithoutMarkingPaid() throws Exception {
        String body = json.writeValueAsString(event(0));
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey test-webhook-key")
                .contentType("application/json").content(body)).andExpect(status().isCreated());
        assertEquals("UNPAID", orders.findById(order.getId()).orElseThrow().getPaymentStatus());
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey test-webhook-key")
                .contentType("application/json").content(body.replace("130000", "130000.5")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void replaysUnrecognizedReceiptWithoutInsertingOrReplacingEvidence() throws Exception {
        var event = event(3000000 + order.getId());
        var legacy = new com.bookstore.entity.PaymentReceipt();
        legacy.setProviderTransactionId(event.id());
        legacy.setPaymentCode(null);
        legacy.setAccountNumber(event.accountNumber());
        legacy.setGateway(event.gateway());
        legacy.setTransferType("in");
        legacy.setAmount(event.transferAmount());
        legacy.setReferenceCode(event.referenceCode());
        legacy.setReceivedAt(Instant.now());
        legacy.setProcessingStatus("REVIEW_REQUIRED");
        legacy.setReason("UNRECOGNIZED_PAYMENT_CODE");
        receipts.saveAndFlush(legacy);
        long before = receipts.count();
        var replay = new SePayDtos.WebhookRequest(event.id(), event.gateway(), event.accountNumber(), null,
                "ECO" + order.getId(), "in", event.transferAmount(), event.referenceCode(), null);
        // A conflicting replay must not replace the original bank transaction.
        service.receive(new SePayDtos.WebhookRequest(event.id(), event.gateway(), event.accountNumber(), null,
                "ECO" + order.getId(), "in", event.transferAmount(), "DIFFERENT-REFERENCE", null));
        assertEquals("UNPAID", orders.findById(order.getId()).orElseThrow().getPaymentStatus());
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey test-webhook-key")
                .contentType("application/json").content(json.writeValueAsString(replay)))
                .andExpect(status().isCreated());
        assertEquals("PAID", orders.findById(order.getId()).orElseThrow().getPaymentStatus());
        assertEquals(before, receipts.count());
        var applied = receipts.findById(legacy.getId()).orElseThrow();
        assertEquals("APPLIED", applied.getProcessingStatus());
        assertNull(applied.getReason());
        assertNull(applied.getPaymentCode());
        assertEquals(event.referenceCode(), applied.getReferenceCode());
        service.receive(replay);
        assertEquals(before, receipts.count());
    }

    @Test
    void twoDistinctTransfersForOneOrderApplyOnlyOnePayment() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        long firstId = 2000000 + order.getId() * 2;
        try {
            var first = pool.submit(() -> { start.await(); service.receive(event(firstId)); return null; });
            var second = pool.submit(() -> { start.await(); service.receive(event(firstId + 1)); return null; });
            start.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        var matched = receipts.findAll().stream().filter(r -> order.getId().equals(r.getOrderId())).toList();
        assertEquals(2, matched.size());
        assertEquals(1, matched.stream().filter(r -> "APPLIED".equals(r.getProcessingStatus())).count());
        assertEquals(1, matched.stream().filter(r -> "REVIEW_REQUIRED".equals(r.getProcessingStatus())).count());
        assertEquals("PAID", orders.findById(order.getId()).orElseThrow().getPaymentStatus());
    }

    @Test
    void concurrentReplayStoresAndAppliesOnce() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        long before = receipts.count();
        try {
            Callable<Void> receive = () -> { start.await(); service.receive(event(order.getId())); return null; };
            var first = pool.submit(receive);
            var second = pool.submit(receive);
            start.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(before + 1, receipts.count());
        assertEquals("PAID", orders.findById(order.getId()).orElseThrow().getPaymentStatus());
        assertEquals(1, receipts.findAll().stream()
                .filter(r -> r.getProviderTransactionId().equals(order.getId()) && "APPLIED".equals(r.getProcessingStatus())).count());
    }
}
