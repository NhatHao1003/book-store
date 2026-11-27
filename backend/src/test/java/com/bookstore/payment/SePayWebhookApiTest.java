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
        order.accountId = 7L;
        order.code = UUID.randomUUID().toString();
        order.paymentMethod = "SEPAY";
        order.paymentStatus = "UNPAID";
        order.status = "PENDING";
        order.total = new BigDecimal("130000.00");
        order.createdAt = Instant.now();
        orders.saveAndFlush(order);
    }

    SePayDtos.WebhookRequest event(long id) {
        return new SePayDtos.WebhookRequest(id, "Vietcombank", "123456789", "ECO" + order.id, "payment", "in",
                new BigDecimal("130000"), "BANK-" + id, null);
    }

    @Test
    void fullyDiscountedSepayRollsBackVoucherStockAndCart() {
        var account=new Account(); account.fullName="Buyer"; account.email=UUID.randomUUID()+"@test.local";
        account.role="CUSTOMER"; account.status="ACTIVE"; account.passwordHash="!test"; accounts.saveAndFlush(account);
        var category=new Category(); category.name="Zero total "+UUID.randomUUID(); category.slug=UUID.randomUUID().toString(); categories.saveAndFlush(category);
        var book=new Book(); book.title="Free book"; book.category=category; book.status="ACTIVE"; book.stock=2;
        book.price=new BigDecimal("500000"); book.originalPrice=book.price; book.coverUrl=""; books.saveAndFlush(book);
        var voucher=new com.bookstore.entity.Promotion(); voucher.code=("FREE_"+UUID.randomUUID()).toUpperCase(java.util.Locale.ROOT); voucher.name="Free";
        voucher.discountType="PERCENT"; voucher.discountValue=new BigDecimal("100"); voucher.minOrderValue=BigDecimal.ZERO;
        voucher.maxDiscountAmount=new BigDecimal("999999"); voucher.usageLimit=1; voucher.active=true;
        voucher.startAt=Instant.now().minusSeconds(60); voucher.endAt=Instant.now().plusSeconds(600); promotions.saveAndFlush(voucher);
        cartService.change(account.id,book.id,1,true); long before=orders.count();
        var request=new CheckoutRequest("Buyer","0901234567",account.email,"123 Test Street","","SEPAY",voucher.code);
        assertEquals("INVALID_PAYMENT_AMOUNT",assertThrows(BusinessException.class,()->orderService.place(account.id,UUID.randomUUID().toString(),request)).code);
        assertEquals(before,orders.count()); assertEquals(0,promotions.findById(voucher.id).orElseThrow().usedCount);
        assertEquals(2,books.findById(book.id).orElseThrow().stock); assertEquals(1,cartService.get(account.id).count());
    }

    @Test
    void createsSepayFromCartAndNeverDecreasesStockTwice() throws Exception {
        var account = new Account();
        account.fullName = "Buyer";
        account.email = UUID.randomUUID() + "@example.test";
        account.role = "CUSTOMER";
        account.status = "ACTIVE";
        account.passwordHash = "!test";
        accounts.saveAndFlush(account);
        var category = new Category();
        category.name = "Payment test " + UUID.randomUUID();
        category.slug = UUID.randomUUID().toString();
        categories.saveAndFlush(category);
        var book = new Book();
        book.title = "Book";
        book.slug = UUID.randomUUID().toString();
        book.category = category;
        book.status = "ACTIVE";
        book.price = new BigDecimal("100000");
        book.originalPrice = book.price;
        book.stock = 5;
        book.coverUrl = "";
        books.saveAndFlush(book);
        var voucher=new com.bookstore.entity.Promotion();
        voucher.code=("SEPAY_"+UUID.randomUUID()).toUpperCase(java.util.Locale.ROOT); voucher.name="Payment voucher"; voucher.discountType="PERCENT";
        voucher.discountValue=BigDecimal.TEN; voucher.minOrderValue=BigDecimal.ZERO; voucher.maxDiscountAmount=new BigDecimal("50000");
        voucher.usageLimit=10; voucher.active=true; voucher.startAt=Instant.now().minusSeconds(60); voucher.endAt=Instant.now().plusSeconds(3600);
        promotions.saveAndFlush(voucher);
        cartService.change(account.id, book.id, 1, true);
        var request = new CheckoutRequest("Buyer", "0901234567", account.email,
                "123 Test Street", "", "SEPAY", voucher.code);
        String key = UUID.randomUUID().toString();
        var buyer = new UsernamePasswordAuthenticationToken(account.id, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        mvc.perform(post("/api/orders?recoverOnly=true").with(authentication(buyer))
                .header("X-Requested-With", "XMLHttpRequest").header("Idempotency-Key", key)
                .contentType("application/json").content(json.writeValueAsString(request)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_RECONFIRM_REQUIRED"));
        assertEquals(5, books.findById(book.id).orElseThrow().stock);
        var placed = orderService.place(account.id, key, request);
        assertEquals("SEPAY", placed.order().paymentMethod());
        assertEquals("UNPAID", placed.order().paymentStatus());
        assertEquals(1,promotions.findById(voucher.id).orElseThrow().usedCount);
        var originalInfo=service.transferInfo(placed.order().id(),account.id);
        promotionService.update(voucher.id,new com.bookstore.dto.AdminDtos.PromotionUpdateRequest("Changed",new BigDecimal("90"),
                BigDecimal.ZERO,new BigDecimal("90000"),10,voucher.startAt,voucher.endAt,false));
        assertEquals(originalInfo,service.transferInfo(placed.order().id(),account.id));
        assertEquals(4, books.findById(book.id).orElseThrow().stock);
        assertFalse(orderService.place(account.id, key, request).created());
        mvc.perform(post("/api/orders?recoverOnly=true").with(authentication(buyer))
                .header("X-Requested-With", "XMLHttpRequest").header("Idempotency-Key", key)
                .contentType("application/json").content(json.writeValueAsString(request)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(placed.order().id()));
        var info = service.transferInfo(placed.order().id(), account.id);
        service.receive(new SePayDtos.WebhookRequest(1000000 + placed.order().id(), "Vietcombank", "123456789",
                info.transferContent(), "payment", "in", info.amount(), "BANK", null));
        service.receive(new SePayDtos.WebhookRequest(1000000 + placed.order().id(), "Vietcombank", "123456789",
                info.transferContent(), "payment", "in", info.amount(), "BANK", null));
        assertEquals("PAID", orders.findById(placed.order().id()).orElseThrow().paymentStatus);
        assertEquals(4, books.findById(book.id).orElseThrow().stock);
        assertEquals(1,promotions.findById(voucher.id).orElseThrow().usedCount);
    }

    @Test
    void qrRequiresOwnerAndDoesNotExposeAnotherCustomersOrder() throws Exception {
        var buyer = new UsernamePasswordAuthenticationToken(7L, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        var stranger = new UsernamePasswordAuthenticationToken(8L, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        mvc.perform(get("/api/orders/" + order.id + "/sepay-payment").with(authentication(buyer)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.transferContent").value("ECO" + order.id));
        mvc.perform(get("/api/orders/" + order.id + "/sepay-payment").with(authentication(stranger)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/orders").with(authentication(buyer)).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rollbackKeepsOrderAndReceiptConsistent() {
        long before = receipts.count();
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager).execute(status -> {
            service.receive(event(order.id));
            throw new IllegalStateException("rollback test");
        }));
        assertEquals(before, receipts.count());
        assertEquals("UNPAID", orders.findById(order.id).orElseThrow().paymentStatus);
    }

    @Test
    void cancellationAndPaymentUseTheSameOrderLock() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var payment = pool.submit(() -> { start.await(); service.receive(event(order.id)); return null; });
            var cancel = pool.submit(() -> {
                start.await();
                try { orderService.cancelUserOrder(order.id, 7L, "Customer cancelled"); }
                catch (BusinessException e) { assertEquals(409, e.status); }
                return null;
            });
            start.countDown();
            payment.get(15, TimeUnit.SECONDS);
            cancel.get(15, TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        var actual = orders.findById(order.id).orElseThrow();
        assertTrue(("PENDING".equals(actual.status) && "PAID".equals(actual.paymentStatus))
                || ("CANCELLED".equals(actual.status) && "UNPAID".equals(actual.paymentStatus)));
    }

    @Test
    void requiresApiKeyButNotJwtOrAjax() throws Exception {
        String body = json.writeValueAsString(event(order.id));
        mvc.perform(post("/api/payments/sepay/ipn").contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey wrong")
                .contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey test-webhook-key")
                .contentType("application/json").content(body)).andExpect(status().isCreated())
                .andExpect(content().json("{\"success\":true}"));
        assertEquals("PAID", orders.findById(order.id).orElseThrow().paymentStatus);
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
        assertEquals("UNPAID", orders.findById(order.id).orElseThrow().paymentStatus);
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey test-webhook-key")
                .contentType("application/json").content(body.replace("130000", "130000.5")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void replaysUnrecognizedReceiptWithoutInsertingOrReplacingEvidence() throws Exception {
        var event = event(3000000 + order.id);
        var legacy = new com.bookstore.entity.PaymentReceipt();
        legacy.providerTransactionId = event.id();
        legacy.paymentCode = null;
        legacy.accountNumber = event.accountNumber();
        legacy.gateway = event.gateway();
        legacy.transferType = "in";
        legacy.amount = event.transferAmount();
        legacy.referenceCode = event.referenceCode();
        legacy.receivedAt = Instant.now();
        legacy.processingStatus = "REVIEW_REQUIRED";
        legacy.reason = "UNRECOGNIZED_PAYMENT_CODE";
        receipts.saveAndFlush(legacy);
        long before = receipts.count();
        var replay = new SePayDtos.WebhookRequest(event.id(), event.gateway(), event.accountNumber(), null,
                "ECO" + order.id, "in", event.transferAmount(), event.referenceCode(), null);
        // A conflicting replay must not replace the original bank transaction.
        service.receive(new SePayDtos.WebhookRequest(event.id(), event.gateway(), event.accountNumber(), null,
                "ECO" + order.id, "in", event.transferAmount(), "DIFFERENT-REFERENCE", null));
        assertEquals("UNPAID", orders.findById(order.id).orElseThrow().paymentStatus);
        mvc.perform(post("/api/payments/sepay/ipn").header("Authorization", "Apikey test-webhook-key")
                .contentType("application/json").content(json.writeValueAsString(replay)))
                .andExpect(status().isCreated());
        assertEquals("PAID", orders.findById(order.id).orElseThrow().paymentStatus);
        assertEquals(before, receipts.count());
        var applied = receipts.findById(legacy.id).orElseThrow();
        assertEquals("APPLIED", applied.processingStatus);
        assertNull(applied.reason);
        assertNull(applied.paymentCode);
        assertEquals(event.referenceCode(), applied.referenceCode);
        service.receive(replay);
        assertEquals(before, receipts.count());
    }

    @Test
    void twoDistinctTransfersForOneOrderApplyOnlyOnePayment() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        long firstId = 2000000 + order.id * 2;
        try {
            var first = pool.submit(() -> { start.await(); service.receive(event(firstId)); return null; });
            var second = pool.submit(() -> { start.await(); service.receive(event(firstId + 1)); return null; });
            start.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        var matched = receipts.findAll().stream().filter(r -> order.id.equals(r.orderId)).toList();
        assertEquals(2, matched.size());
        assertEquals(1, matched.stream().filter(r -> "APPLIED".equals(r.processingStatus)).count());
        assertEquals(1, matched.stream().filter(r -> "REVIEW_REQUIRED".equals(r.processingStatus)).count());
        assertEquals("PAID", orders.findById(order.id).orElseThrow().paymentStatus);
    }

    @Test
    void concurrentReplayStoresAndAppliesOnce() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        long before = receipts.count();
        try {
            Callable<Void> receive = () -> { start.await(); service.receive(event(order.id)); return null; };
            var first = pool.submit(receive);
            var second = pool.submit(receive);
            start.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(before + 1, receipts.count());
        assertEquals("PAID", orders.findById(order.id).orElseThrow().paymentStatus);
        assertEquals(1, receipts.findAll().stream()
                .filter(r -> r.providerTransactionId.equals(order.id) && "APPLIED".equals(r.processingStatus)).count());
    }
}
