package com.bookstore.service;

import com.bookstore.dto.ApiDtos.*;
import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.bookstore.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class OrderService {
    private final AccountRepository accounts;

    private final BookRepository books;

    private final OrderRepository orders;

    private final OrderStatusHistoryRepository histories;

    private final PromotionService promotions;

    private final CartService cart;

    public OrderService(AccountRepository a, BookRepository b, OrderRepository o, OrderStatusHistoryRepository h,
                        PromotionService p, CartService c) {
        accounts = a;
        books = b;
        orders = o;
        histories = h;
        promotions = p;
        cart = c;
    }

    @Transactional
    public Placement place(Long accountId, String key, Map<Integer, Integer> quantities, CheckoutRequest request) {
        if (key == null || !key.matches("[a-zA-Z0-9-]{16,80}"))
            throw new BusinessException(400, "INVALID_REQUEST_KEY", "Thiếu Idempotency-Key hợp lệ.");
        var account = accounts.lockById(accountId)
                .orElseThrow(() -> new BusinessException(401, "UNAUTHENTICATED", "Vui lòng đăng nhập lại."));
        if (!"ACTIVE".equals(account.status) || !"CUSTOMER".equals(account.role))
            throw new BusinessException(403, "FORBIDDEN", "Tài khoản không được phép đặt hàng.");
        var previous = orders.findByAccountIdAndRequestKey(accountId, key);
        if (previous.isPresent())
            return new Placement(response(previous.get()), false);
        if (quantities.isEmpty())
            throw new BusinessException(400, "EMPTY_CART", "Giỏ hàng đang trống.");
        Order order = new Order();
        order.accountId = accountId;
        order.requestKey = key;
        order.code = "ORD-" + LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE) + "-" +
                UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);
        order.receiverName = request.receiverName().trim();
        order.receiverPhone = request.receiverPhone();
        order.email = request.email().trim();
        order.shippingAddress = request.shippingAddress().trim();
        order.note = request.note();
        order.status = "PENDING";
        order.paymentStatus = "UNPAID";
        order.paymentMethod = "COD";
        order.createdAt = Instant.now();
        order.subtotal = BigDecimal.ZERO;
        // Deterministic lock order prevents deadlocks between multi-book checkouts.
        for (var entry : new TreeMap<>(quantities).entrySet()) {
            var b = books.lockById(entry.getKey()).orElseThrow(
                    () -> new BusinessException(409, "BOOK_UNAVAILABLE", "Sách trong giỏ không còn khả dụng."));
            int qty = entry.getValue();
            if (!"ACTIVE".equals(b.status) || qty < 1 || qty > b.stock)
                throw new BusinessException(409, "INSUFFICIENT_STOCK",
                        "Sách “" + b.title + "” chỉ còn " + b.stock + " cuốn.");
            OrderItem item = new OrderItem();
            item.order = order;
            item.bookId = b.id;
            item.bookTitle = b.title;
            item.unitPrice = b.price;
            item.quantity = qty;
            item.lineTotal = b.price.multiply(BigDecimal.valueOf(qty));
            order.items.add(item);
            order.subtotal = order.subtotal.add(item.lineTotal);
        }
        order.discountAmount = BigDecimal.ZERO;
        String code = promotions.normalize(request.promotionCode());
        if (code != null) {
            var p = promotions.find(code, true);
            order.discountAmount = promotions.discount(p, order.subtotal);
            p.usedCount++;
            order.promotionCode = p.code;
        }
        order.shippingFee = cart.shipping(order.subtotal);
        order.total = order.subtotal.add(order.shippingFee).subtract(order.discountAmount);
        for (var item : order.items)
            if (books.decreaseStock(item.bookId, item.quantity) != 1)
                throw new BusinessException(409, "INSUFFICIENT_STOCK",
                        "Tồn kho vừa thay đổi. Vui lòng kiểm tra giỏ hàng.");
        orders.saveAndFlush(order);
        var history = new OrderStatusHistory();
        history.orderId = order.id;
        history.status = "PENDING";
        history.changedBy = accountId;
        history.changedAt = order.createdAt;
        history.note = "Đặt hàng COD";
        histories.save(history);
        return new Placement(response(order), true);
    }

    public record Placement(OrderResponse order, boolean created) {
    }

    @Transactional(readOnly = true)
    public OrderResponse detail(Long id, Long accountId) {
        return response(orders.findByIdAndAccountId(id, accountId)
                .orElseThrow(() -> new BusinessException(404, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.")));
    }

    private OrderResponse response(Order o) {
        return new OrderResponse(o.id, o.code, o.receiverName, o.items.stream().mapToInt(i -> i.quantity).sum(),
                o.subtotal, o.discountAmount, o.shippingFee, o.total, o.status, o.paymentStatus, o.paymentMethod,
                o.createdAt, o.items.stream()
                .map(i -> new OrderItemResponse(i.bookId, i.bookTitle, i.unitPrice, i.quantity, i.lineTotal)).toList());
    }
}
