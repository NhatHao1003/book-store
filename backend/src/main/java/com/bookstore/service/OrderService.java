package com.bookstore.service;

import com.bookstore.dto.ApiDtos.*;
import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.bookstore.exception.BusinessException;
import com.bookstore.payment.SePayProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import org.springframework.data.domain.*;

@Service
public class OrderService {
    private final AccountRepository accounts;

    private final BookRepository books;

    private final OrderRepository orders;

    private final OrderStatusHistoryRepository histories;

    private final PromotionService promotions;

    private final CartService cart;

    private final SePayProperties sepay;

    public OrderService(AccountRepository a, BookRepository b, OrderRepository o, OrderStatusHistoryRepository h,
                        PromotionService p, CartService c, SePayProperties sepay) {
        accounts = a;
        books = b;
        orders = o;
        histories = h;
        promotions = p;
        cart = c;
        this.sepay = sepay;
    }

    @Transactional
    public Placement place(Long accountId, String key, CheckoutRequest request) {
        return place(accountId, key, request, false);
    }

    @Transactional
    public Placement place(Long accountId, String key, CheckoutRequest request, boolean recoverOnly) {
        if (key == null || !key.matches("[a-zA-Z0-9-]{16,80}"))
            throw new BusinessException(400, "INVALID_REQUEST_KEY", "Thiếu Idempotency-Key hợp lệ.");
        var account = accounts.lockById(accountId)
                .orElseThrow(() -> new BusinessException(401, "UNAUTHENTICATED", "Vui lòng đăng nhập lại."));
        if (!"ACTIVE".equals(account.status) || !"CUSTOMER".equals(account.role))
            throw new BusinessException(403, "FORBIDDEN", "Tài khoản không được phép đặt hàng.");
        var previous = orders.findByAccountIdAndRequestKey(accountId, key);
        if (previous.isPresent()) {
            var old = previous.get();
            if (!Objects.equals(old.paymentMethod, request.paymentMethod())
                    || !Objects.equals(old.receiverName, request.receiverName().trim())
                    || !Objects.equals(old.receiverPhone, request.receiverPhone())
                    || !Objects.equals(old.email, request.email().trim())
                    || !Objects.equals(old.shippingAddress, request.shippingAddress().trim())
                    || !Objects.equals(old.note, request.note())
                    || !Objects.equals(old.promotionCode, promotions.normalize(request.promotionCode())))
                throw new BusinessException(409, "REQUEST_KEY_REUSED", "Thông tin đặt hàng đã thay đổi. Vui lòng dùng yêu cầu mới.");
            return new Placement(response(old), false);
        }
        if (recoverOnly)
            throw new BusinessException(409, "CHECKOUT_RECONFIRM_REQUIRED",
                    "Chưa tìm thấy đơn của yêu cầu trước. Vui lòng kiểm tra lại giỏ và xác nhận đặt hàng.");
        if (!Set.of("COD", "SEPAY").contains(request.paymentMethod()))
            throw new BusinessException(400, "INVALID_PAYMENT_METHOD", "Phương thức thanh toán không hợp lệ.");
        if ("SEPAY".equals(request.paymentMethod()) && (!sepay.isEnabled() || !sepay.configured()))
            throw new BusinessException(503, "SEPAY_DISABLED", "Thanh toán chuyển khoản đang tạm dừng.");
        var persistentCart = cart.lockCart(accountId);
        var quantities = cart.quantities(persistentCart);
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
        order.paymentMethod = request.paymentMethod();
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
        if ("SEPAY".equals(order.paymentMethod)
                && (order.total.signum() <= 0 || order.total.stripTrailingZeros().scale() > 0))
            throw new BusinessException(400, "INVALID_PAYMENT_AMOUNT", "Số tiền chuyển khoản phải là số nguyên VND dương.");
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
        history.note = "Đặt hàng " + order.paymentMethod;
        histories.save(history);
        cart.clear(persistentCart);
        return new Placement(response(order), true);
    }

    public record Placement(OrderResponse order, boolean created) {
    }

    @Transactional(readOnly = true)
    public OrderResponse detail(Long id, Long accountId) {
        return response(orders.findByIdAndAccountId(id, accountId)
                .orElseThrow(() -> new BusinessException(404, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.")));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> userOrders(Long accountId) {
        return orders.findByAccountIdOrderByCreatedAtDescIdDesc(accountId).stream().map(this::response).toList();
    }

    @Transactional
    public OrderResponse cancelUserOrder(Long id, Long accountId, String reason) {
        var order = orders.lockById(id).orElseThrow(this::notFound);
        if (!Objects.equals(order.accountId, accountId))
            throw notFound();
        if (!"PENDING".equals(order.status) || !"UNPAID".equals(order.paymentStatus))
            throw conflict();
        String trimmedReason = reason == null || reason.isBlank() ? "Khách hàng hủy đơn" : reason.trim();
        if (trimmedReason.length() > 255)
            throw new BusinessException(400, "CANCELLATION_REASON_TOO_LONG", "Lý do hủy tối đa 255 ký tự.");
        for (var item : order.items.stream().sorted(Comparator.comparing(i -> i.bookId)).toList()) {
            var book = books.lockById(item.bookId).orElseThrow(this::conflict);
            if (item.quantity < 1 || book.soldQuantity < item.quantity || book.stock > Integer.MAX_VALUE - item.quantity)
                throw conflict();
            book.stock += item.quantity;
            book.soldQuantity -= item.quantity;
        }
        if (order.promotionCode != null) {
            var promotion = promotions.find(order.promotionCode, true);
            if (promotion.usedCount < 1) throw conflict();
            promotion.usedCount--;
        }
        order.status = "CANCELLED";
        var history = new OrderStatusHistory();
        history.orderId = id;
        history.status = "CANCELLED";
        history.changedBy = accountId;
        history.changedAt = Instant.now();
        history.note = trimmedReason;
        histories.saveAndFlush(history);
        return response(order);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderRow> adminList(String q, String status, LocalDate from, LocalDate to, Pageable page) {
        if (status != null && !Set.of("PENDING", "CONFIRMED", "SHIPPING", "DELIVERED", "CANCELLED").contains(status)
                || from != null && to != null && from.isAfter(to))
            throw new BusinessException(400, "INVALID_FILTER", "Trạng thái hoặc khoảng ngày không hợp lệ.");
        var zone = ZoneId.of("Asia/Bangkok");
        var sorted = PageRequest.of(page.getPageNumber(), page.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return AdminDtos.page(orders.findAll((root, query, cb) -> {
            var conditions = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (status != null)
                conditions.add(cb.equal(root.get("status"), status));
            if (from != null)
                conditions.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from.atStartOfDay(zone).toInstant()));
            if (to != null)
                conditions.add(cb.lessThan(root.get("createdAt"), to.plusDays(1).atStartOfDay(zone).toInstant()));
            if (q != null && !q.isBlank()) {
                String term = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                        .replace("_", "\\_") + "%";
                conditions.add(cb.or(cb.like(cb.lower(root.get("code")), term, '\\'),
                        cb.like(cb.lower(root.get("receiverName")), term, '\\')));
            }
            return cb.and(conditions.toArray(jakarta.persistence.criteria.Predicate[]::new));
        }, sorted).map(o -> new OrderRow(o.id, o.code, o.receiverName, o.total, o.status, o.paymentStatus,
                o.paymentMethod, o.createdAt)));
    }

    @Transactional(readOnly = true)
    public OrderDetail adminDetail(Long id) {
        return adminResponse(orders.findById(id).orElseThrow(this::notFound));
    }

    @Transactional
    public OrderDetail transition(Long id, Long adminId, OrderStatusRequest request) {
        var order = orders.lockById(id).orElseThrow(this::notFound);
        if (order.status.equals(request.targetStatus()))
            return adminResponse(order);
        if (!order.status.equals(request.expectedStatus()))
            throw conflict();
        boolean cancel = "CANCELLED".equals(request.targetStatus());
        if (!cancel && "SEPAY".equals(order.paymentMethod) && !"PAID".equals(order.paymentStatus))
            throw conflict();
        boolean allowed = switch (order.status) {
            case "PENDING" -> "CONFIRMED".equals(request.targetStatus()) || cancel;
            case "CONFIRMED" -> "SHIPPING".equals(request.targetStatus()) || cancel;
            case "SHIPPING" -> "DELIVERED".equals(request.targetStatus());
            default -> false;
        };
        if (!allowed)
            throw conflict();
        String reason = request.reason() == null ? null : request.reason().trim();
        if (cancel) {
            if (reason == null || reason.isBlank() || reason.length() > 255)
                throw new BusinessException(400, "CANCELLATION_REASON_REQUIRED", "Nhập lý do hủy từ 1 đến 255 ký tự.");
            if (!"UNPAID".equals(order.paymentStatus))
                throw conflict();
            for (var item : order.items.stream().sorted(Comparator.comparing(i -> i.bookId)).toList()) {
                var book = books.lockById(item.bookId).orElseThrow(this::conflict);
                if (item.quantity < 1 || book.soldQuantity < item.quantity ||
                        book.stock > Integer.MAX_VALUE - item.quantity)
                    throw conflict();
                book.stock += item.quantity;
                book.soldQuantity -= item.quantity;
            }
            if (order.promotionCode != null) {
                var promotion = promotions.find(order.promotionCode, true);
                if (promotion.usedCount < 1)
                    throw conflict();
                promotion.usedCount--;
            }
        }
        order.status = request.targetStatus();
        var changedAt = Instant.now();
        if ("DELIVERED".equals(order.status)) {
            order.completedAt = changedAt;
            if ("COD".equals(order.paymentMethod)) {
                order.paymentStatus = "PAID";
                order.paidAt = changedAt;
            }
        }
        var history = new OrderStatusHistory();
        history.orderId = id;
        history.status = order.status;
        history.changedBy = adminId;
        history.changedAt = changedAt;
        history.note = cancel ? reason : null;
        histories.saveAndFlush(history);
        return adminResponse(order);
    }

    private OrderDetail adminResponse(Order order) {
        var history = histories.findByOrderIdOrderByChangedAtAscIdAsc(order.id);
        var names = new HashMap<Long, String>();
        accounts.findAllById(history.stream().map(h -> h.changedBy).filter(Objects::nonNull).distinct().toList())
                .forEach(a -> names.put(a.id, a.fullName));
        return new OrderDetail(response(order), order.email, order.receiverPhone, order.shippingAddress, order.note,
                history.stream()
                        .map(h -> new OrderHistoryRow(h.status, h.changedBy, names.get(h.changedBy), h.changedAt,
                                h.note)).toList());
    }

    private BusinessException notFound() {
        return new BusinessException(404, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
    }

    private BusinessException conflict() {
        return new BusinessException(409, "ORDER_CONFLICT",
                "Đơn hàng hoặc bộ đếm tồn kho đã thay đổi. Vui lòng tải lại.");
    }

    private OrderResponse response(Order o) {
        return new OrderResponse(o.id, o.code, o.receiverName, o.receiverPhone, o.shippingAddress, o.note,
                o.items.stream().mapToInt(i -> i.quantity).sum(),
                o.subtotal, o.discountAmount, o.shippingFee, o.total, o.status, o.paymentStatus, o.paymentMethod,
                o.createdAt, o.items.stream()
                .map(i -> new OrderItemResponse(i.bookId, i.bookTitle, i.unitPrice, i.quantity, i.lineTotal)).toList());
    }
}
