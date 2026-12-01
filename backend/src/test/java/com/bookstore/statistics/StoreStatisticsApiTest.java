package com.bookstore.statistics;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import com.bookstore.entity.Book;
import com.bookstore.repository.BookRepository;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.config.import=",
        "spring.datasource.url=jdbc:h2:mem:store_statistics;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.datasource.hikari.connection-init-sql=SET TIME ZONE 'UTC'",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=false"})
@ContextConfiguration(initializers = com.bookstore.CommerceApiTest.TestDatabaseGuard.class)
@AutoConfigureMockMvc
@Transactional
class StoreStatisticsApiTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BookRepository books;
    @Autowired com.bookstore.repository.OrderRepository orders;
    @Autowired jakarta.persistence.EntityManager entityManager;

    private org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return authentication(new UsernamePasswordAuthenticationToken(42L, null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    @Test
    void emptyReportIncludesEveryLocalDayAndZeroMetrics() throws Exception {
        mvc.perform(get("/api/admin/statistics").param("from", "2026-11-01").param("to", "2026-11-02")
                .with(authentication(new UsernamePasswordAuthenticationToken(42L, null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("Asia/Bangkok"))
                .andExpect(jsonPath("$.summary.revenue").value(0))
                .andExpect(jsonPath("$.summary.completedOrders").value(0))
                .andExpect(jsonPath("$.daily.length()").value(2))
                .andExpect(jsonPath("$.daily[0].day").value("2026-11-01"))
                .andExpect(jsonPath("$.topBooks").isEmpty());
    }

    @Test
    void countsCompletionAndCollectionSeparatelyWithoutMultiplyingOrderMoney() throws Exception {
        var a = book("Current title A", 2);
        var b = book("Book B", 10);
        a.setStatus("INACTIVE");
        books.saveAndFlush(a);
        order(101, "DELIVERED", "PAID", "COD", "2026-10-20T00:00:00Z", "2026-11-01T00:00:00Z", "2026-11-01T00:00:00Z", 30000, 3000, 5000);
        item(101, a.getId(), "Old title A", 2, 10000); item(101, b.getId(), "Book B", 1, 10000);
        order(102, "CONFIRMED", "PAID", "SEPAY", "2026-11-01T01:00:00Z", null, "2026-11-02T16:59:59Z", 20000, 0, 5000);
        item(102, b.getId(), "Book B", 2, 10000);
        order(103, "DELIVERED", "PAID", "COD", "2026-11-01T01:00:00Z", "2026-11-02T17:00:00Z", "2026-11-02T17:00:00Z", 90000, 0, 0);
        item(103, a.getId(), "New title A", 9, 10000);
        order(104, "CANCELLED", "PAID", "SEPAY", "2026-11-01T01:00:00Z", "2026-11-01T01:00:00Z", "2026-11-01T01:00:00Z", 80000, 0, 0);
        item(104, a.getId(), "A", 8, 10000);
        order(105, "PENDING", "UNPAID", "COD", "2026-11-02T12:00:00Z", null, null, 10000, 0, 0);
        order(106, "DELIVERED", "PAID", "COD", "2026-10-01T00:00:00Z", "2026-10-31T17:00:00Z", "2026-10-31T17:00:00Z", 5000, 0, 0);
        item(106, a.getId(), "New title A", 1, 5000);
        order(107, "DELIVERED", "PAID", "COD", "2026-10-01T00:00:00Z", "2026-10-31T16:59:59Z", "2026-10-31T16:59:59Z", 15000, 0, 0);
        item(107, b.getId(), "B", 1, 15000);
        order(108, "DELIVERED", "PAID", "COD", "2025-01-01T00:00:00Z", null, null, 70000, 0, 0);

        mvc.perform(get("/api/admin/statistics").param("from", "2026-11-01").param("to", "2026-11-02").with(admin()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.summary.revenue").value(32000))
                .andExpect(jsonPath("$.summary.completedOrders").value(2))
                .andExpect(jsonPath("$.summary.unitsSold").value(4))
                .andExpect(jsonPath("$.summary.averageOrderValue").value(16000))
                .andExpect(jsonPath("$.summary.discounts").value(3000))
                .andExpect(jsonPath("$.summary.shippingFees").value(5000))
                .andExpect(jsonPath("$.previousFrom").value("2026-10-30"))
                .andExpect(jsonPath("$.previousTo").value("2026-10-31"))
                .andExpect(jsonPath("$.previousSummary.revenue").value(15000))
                .andExpect(jsonPath("$.daily[0].revenue").value(32000))
                .andExpect(jsonPath("$.daily[1].revenue").value(0))
                .andExpect(jsonPath("$.topBooks.length()").value(2))
                .andExpect(jsonPath("$.topBooks[0].bookId").value(a.getId()))
                .andExpect(jsonPath("$.topBooks[0].title").value("Current title A"))
                .andExpect(jsonPath("$.topBooks[0].quantity").value(3))
                .andExpect(jsonPath("$.topBooks[0].orderCount").value(2))
                .andExpect(jsonPath("$.topBooks[0].grossSales").value(25000))
                .andExpect(jsonPath("$.payments.collectedAmount").value(62000))
                .andExpect(jsonPath("$.payments.codAmount").value(37000))
                .andExpect(jsonPath("$.payments.sepayAmount").value(25000))
                .andExpect(jsonPath("$.orders.createdOrders").value(4))
                .andExpect(jsonPath("$.orders.cancelledOrders").value(1))
                .andExpect(jsonPath("$.orders.unpaidOrders").value(1))
                .andExpect(jsonPath("$.dataQuality.undatedCompletedOrders").value(1))
                .andExpect(jsonPath("$.dataQuality.undatedPaidOrders").value(1));
    }

    @Test
    void rejectsNonAdminsInvalidDatesAndInvalidTopLimits() throws Exception {
        mvc.perform(get("/api/admin/statistics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/statistics").with(authentication(new UsernamePasswordAuthenticationToken(1L, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")))))).andExpect(status().isForbidden());
        for (String[] dates : List.of(new String[]{"2026-11-02", "2026-11-01"}, new String[]{"2025-01-01", "2026-01-02"}))
            mvc.perform(get("/api/admin/statistics").param("from", dates[0]).param("to", dates[1]).with(admin()))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
        mvc.perform(get("/api/admin/statistics").param("top", "100").with(admin())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/statistics").param("from", "not-a-date").with(admin())).andExpect(status().isBadRequest());
    }

    private Book book(String title, int stock) {
        var book = new Book(); book.setTitle(title); book.setStatus("ACTIVE"); book.setStock(stock);
        book.setSoldQuantity(999); book.setPrice(BigDecimal.TEN); book.setOriginalPrice(BigDecimal.TEN);
        return books.saveAndFlush(book);
    }

    @Test
    void ormStoredInstantsAgreeWithUtcPlusSevenQueryBoundaries() throws Exception {
        var order = new com.bookstore.entity.Order();
        order.setCode("UTC-BOUNDARY"); order.setStatus("DELIVERED"); order.setPaymentStatus("PAID");
        order.setPaymentMethod("COD"); order.setCreatedAt(Instant.parse("2026-10-30T00:00:00Z"));
        order.setCompletedAt(Instant.parse("2026-10-31T17:00:00Z")); order.setPaidAt(order.getCompletedAt());
        order.setSubtotal(BigDecimal.valueOf(12345)); order.setTotal(order.getSubtotal());
        order.setDiscountAmount(BigDecimal.ZERO); order.setShippingFee(BigDecimal.ZERO);
        orders.saveAndFlush(order); entityManager.clear();
        mvc.perform(get("/api/admin/statistics").param("from", "2026-11-01").param("to", "2026-11-01").with(admin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.revenue").value(12345))
                .andExpect(jsonPath("$.payments.collectedAmount").value(12345))
                .andExpect(jsonPath("$.daily[0].revenue").value(12345));
    }

    private void order(long id, String status, String payment, String method, String created, String completed, String paid,
                       int subtotal, int discount, int shipping) {
        jdbc.update("INSERT INTO orders(id,code,status,payment_status,payment_method,created_at,completed_at,paid_at,subtotal,discount_amount,shipping_fee,total) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                id, "STAT-" + id, status, payment, method, timestamp(created), timestamp(completed), timestamp(paid),
                subtotal, discount, shipping, subtotal - discount + shipping);
    }
    private LocalDateTime timestamp(String value) { return value == null ? null : LocalDateTime.ofInstant(Instant.parse(value), ZoneOffset.UTC); }
    private void item(long orderId, int bookId, String title, int quantity, int unitPrice) {
        jdbc.update("INSERT INTO order_items(order_id,book_id,book_title,quantity,unit_price,line_total) VALUES (?,?,?,?,?,?)",
                orderId, bookId, title, quantity, unitPrice, quantity * unitPrice);
    }
}
