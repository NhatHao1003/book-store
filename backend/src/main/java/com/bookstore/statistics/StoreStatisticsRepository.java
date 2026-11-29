package com.bookstore.statistics;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.Instant;
import java.util.List;
import static com.bookstore.statistics.StoreStatisticsDtos.*;

@Repository
public class StoreStatisticsRepository {
    private static final String COMPLETED = "o.status='DELIVERED' AND o.payment_status='PAID' "
            + "AND o.completed_at>=? AND o.completed_at<?";
    private final JdbcTemplate jdbc;

    public StoreStatisticsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // Native DATETIME queries must bind UTC wall time, independently of the JVM time zone.
    private static LocalDateTime utc(Instant instant) { return LocalDateTime.ofInstant(instant, ZoneOffset.UTC); }

    public Summary summary(Instant start, Instant end) {
        var units = jdbc.queryForObject("SELECT COALESCE(SUM(i.quantity),0) FROM order_items i "
                + "JOIN orders o ON o.id=i.order_id WHERE " + COMPLETED,
                Long.class, utc(start), utc(end));
        // Aggregate money at order level so multi-line orders do not multiply revenue.
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS orders_count, COALESCE(SUM(o.subtotal-o.discount_amount),0) AS revenue,
                       COALESCE(SUM(o.discount_amount),0) AS discounts, COALESCE(SUM(o.shipping_fee),0) AS shipping
                FROM orders o WHERE """ + " " + COMPLETED, (rs, n) -> {
            long count = rs.getLong("orders_count");
            var revenue = rs.getBigDecimal("revenue");
            return new Summary(revenue, count, units,
                    count == 0 ? java.math.BigDecimal.ZERO : revenue.divide(java.math.BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP),
                    rs.getBigDecimal("discounts"), rs.getBigDecimal("shipping"));
        }, utc(start), utc(end));
    }

    public List<Daily> daily(Instant start, Instant end) {
        return jdbc.query("""
                SELECT CAST(o.completed_at + INTERVAL '7' HOUR AS DATE) AS sale_day,
                       SUM(o.subtotal-o.discount_amount) AS revenue, COUNT(*) AS orders_count
                FROM orders o WHERE """ + " " + COMPLETED + " GROUP BY sale_day ORDER BY sale_day",
                (rs, n) -> new Daily(rs.getDate("sale_day").toLocalDate(), rs.getBigDecimal("revenue"), rs.getLong("orders_count")),
                utc(start), utc(end));
    }

    public List<TopBook> topBooks(Instant start, Instant end, int limit) {
        return jdbc.query("""
                SELECT i.book_id, COALESCE(MAX(b.title),MAX(i.book_title)) AS title,
                       SUM(i.quantity) AS quantity, COUNT(DISTINCT o.id) AS order_count,
                       SUM(i.line_total) AS gross_sales, MAX(b.stock_quantity) AS stock
                FROM order_items i JOIN orders o ON o.id=i.order_id LEFT JOIN books b ON b.id=i.book_id
                WHERE """ + " " + COMPLETED + " GROUP BY i.book_id ORDER BY quantity DESC, gross_sales DESC, i.book_id LIMIT ?",
                (rs, n) -> new TopBook(rs.getInt("book_id"), rs.getString("title"), rs.getLong("quantity"),
                        rs.getLong("order_count"), rs.getBigDecimal("gross_sales"), rs.getObject("stock", Integer.class)),
                utc(start), utc(end), limit);
    }

    public OrderCohort orders(Instant start, Instant end) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS created,
                       COALESCE(SUM(CASE WHEN status='PENDING' THEN 1 ELSE 0 END),0) AS pending,
                       COALESCE(SUM(CASE WHEN status='CONFIRMED' THEN 1 ELSE 0 END),0) AS confirmed,
                       COALESCE(SUM(CASE WHEN status='SHIPPING' THEN 1 ELSE 0 END),0) AS shipping,
                       COALESCE(SUM(CASE WHEN status='DELIVERED' THEN 1 ELSE 0 END),0) AS delivered,
                       COALESCE(SUM(CASE WHEN status='CANCELLED' THEN 1 ELSE 0 END),0) AS cancelled,
                       COALESCE(SUM(CASE WHEN payment_status='UNPAID' AND status<>'CANCELLED' THEN 1 ELSE 0 END),0) AS unpaid,
                       COALESCE(SUM(CASE WHEN payment_status='UNPAID' AND status<>'CANCELLED' THEN total ELSE 0 END),0) AS unpaid_amount
                FROM orders WHERE created_at>=? AND created_at<?
                """, (rs, n) -> new OrderCohort(rs.getLong("created"), rs.getLong("pending"), rs.getLong("confirmed"),
                rs.getLong("shipping"), rs.getLong("delivered"), rs.getLong("cancelled"), rs.getLong("unpaid"), rs.getBigDecimal("unpaid_amount")),
                utc(start), utc(end));
    }

    public Payments payments(Instant start, Instant end) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS paid, COALESCE(SUM(total),0) AS collected,
                       COALESCE(SUM(CASE WHEN payment_method='COD' THEN total ELSE 0 END),0) AS cod,
                       COALESCE(SUM(CASE WHEN payment_method='SEPAY' THEN total ELSE 0 END),0) AS sepay
                FROM orders WHERE payment_status='PAID' AND status<>'CANCELLED' AND paid_at>=? AND paid_at<?
                """, (rs, n) -> new Payments(rs.getLong("paid"), rs.getBigDecimal("collected"), rs.getBigDecimal("cod"), rs.getBigDecimal("sepay")),
                utc(start), utc(end));
    }

    public long overduePendingOrders(Instant before) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE status='PENDING' AND created_at<?",
                Long.class, utc(before));
    }

    public DataQuality dataQuality() {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN status='DELIVERED' AND payment_status='PAID' AND completed_at IS NULL THEN 1 ELSE 0 END),0) AS undated_completed,
                       COALESCE(SUM(CASE WHEN payment_status='PAID' AND status<>'CANCELLED' AND paid_at IS NULL THEN 1 ELSE 0 END),0) AS undated_paid
                FROM orders
                """, (rs, n) -> new DataQuality(rs.getLong("undated_completed"), rs.getLong("undated_paid")));
    }
}
