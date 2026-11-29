package com.bookstore.statistics;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class StoreStatisticsDtos {
    private StoreStatisticsDtos() {}

    public record Summary(BigDecimal revenue, long completedOrders, long unitsSold,
                          BigDecimal averageOrderValue, BigDecimal discounts, BigDecimal shippingFees) {}
    public record Daily(LocalDate day, BigDecimal revenue, long completedOrders) {}
    public record TopBook(int bookId, String title, long quantity, long orderCount,
                          BigDecimal grossSales, Integer stock) {}
    public record OrderCohort(long createdOrders, long pendingOrders, long confirmedOrders, long shippingOrders,
                              long deliveredOrders, long cancelledOrders, long unpaidOrders, BigDecimal unpaidAmount) {}
    public record Payments(long paidOrders, BigDecimal collectedAmount, BigDecimal codAmount, BigDecimal sepayAmount) {}
    public record DataQuality(long undatedCompletedOrders, long undatedPaidOrders) {}
    public record Dashboard(LocalDate from, LocalDate to, String timezone, LocalDate previousFrom, LocalDate previousTo,
                            Summary summary, Summary previousSummary, List<Daily> daily, List<TopBook> topBooks,
                            OrderCohort orders, Payments payments, long overduePendingOrders, DataQuality dataQuality) {}
}
