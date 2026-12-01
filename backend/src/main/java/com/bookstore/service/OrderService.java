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
        if (!"ACTIVE".equals(account.getStatus()) || !"CUSTOMER".equals(account.getRole()))
            throw new BusinessException(403, "FORBIDDEN", "Tài khoản không được phép đặt hàng.");
        var previous = orders.findByAccountIdAndRequestKey(accountId, key);
        if (previous.isPresent()) {
            var old = previous.get();
            if (!Objects.equals(old.getPaymentMethod(), request.paymentMethod())
                    || !Objects.equals(old.getReceiverName(), request.receiverName().trim())
                    || !Objects.equals(old.getReceiverPhone(), request.receiverPhone())
                    || !Objects.equals(old.getEmail(), request.email().trim())
                    || !Objects.equals(old.getShippingAddress(), request.shippingAddress().trim())
                    || !Objects.equals(old.getNote(), request.note())
                    || !Objects.equals(old.getPromotionCode(), promotions.normalize(request.promotionCode())))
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
        order.setAccountId(accountId);
        order.setRequestKey(key);
        order.setCode("ORD-" + LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE) + "-" +
                UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT));
        order.setReceiverName(request.receiverName().trim());
        order.setReceiverPhone(request.receiverPhone());
        order.setEmail(request.email().trim());
        order.setShippingAddress(request.shippingAddress().trim());
        order.setNote(request.note());
        order.setStatus("PENDING");
        order.setPaymentStatus("UNPAID");
        order.setPaymentMethod(request.paymentMethod());
        order.setCreatedAt(Instant.now());
        order.setSubtotal(BigDecimal.ZERO);
        // Deterministic lock order prevents deadlocks between multi-book checkouts.
        for (var entry : new TreeMap<>(quantities).entrySet()) {
            var b = books.lockById(entry.getKey()).orElseThrow(
                    () -> new BusinessException(409, "BOOK_UNAVAILABLE", "Sách trong giỏ không còn khả dụng."));
            int qty = entry.getValue();
            if (!"ACTIVE".equals(b.getStatus()) || qty < 1 || qty > b.getStock())
                throw new BusinessException(409, "INSUFFICIENT_STOCK",
                        "Sách “" + b.getTitle() + "” chỉ còn " + b.getStock() + " cuốn.");
            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setBookId(b.getId());
            item.setBookTitle(b.getTitle());
            item.setUnitPrice(b.getPrice());
            item.setQuantity(qty);
            item.setLineTotal(b.getPrice().multiply(BigDecimal.valueOf(qty)));
            order.getItems().add(item);
            order.setSubtotal(order.getSubtotal().add(item.getLineTotal()));
        }
        order.setDiscountAmount(BigDecimal.ZERO);
        String code = promotions.normalize(request.promotionCode());
        if (code != null) {
            var p = promotions.find(code, true);
            order.setDiscountAmount(promotions.discount(p, order.getSubtotal()));
            p.setUsedCount(p.getUsedCount() + 1);
            order.setPromotionCode(p.getCode());
        }
        order.setShippingFee(cart.shipping(order.getSubtotal()));
        order.setTotal(order.getSubtotal().add(order.getShippingFee()).subtract(order.getDiscountAmount()));
        if ("SEPAY".equals(order.getPaymentMethod())
                && (order.getTotal().signum() <= 0 || order.getTotal().stripTrailingZeros().scale() > 0))
            throw new BusinessException(400, "INVALID_PAYMENT_AMOUNT", "Số tiền chuyển khoản phải là số nguyên VND dương.");
        for (var item : order.getItems())
            if (books.decreaseStock(item.getBookId(), item.getQuantity()) != 1)
                throw new BusinessException(409, "INSUFFICIENT_STOCK",
                        "Tồn kho vừa thay đổi. Vui lòng kiểm tra giỏ hàng.");
        orders.saveAndFlush(order);
        var history = new OrderStatusHistory();
        history.setOrderId(order.getId());
        history.setStatus("PENDING");
        history.setChangedBy(accountId);
        history.setChangedAt(order.getCreatedAt());
        history.setNote("Đặt hàng " + order.getPaymentMethod());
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
        if (!Objects.equals(order.getAccountId(), accountId))
            throw notFound();
        if (!"PENDING".equals(order.getStatus()) || !"UNPAID".equals(order.getPaymentStatus()))
            throw conflict();
        String trimmedReason = reason == null || reason.isBlank() ? "Khách hàng hủy đơn" : reason.trim();
        if (trimmedReason.length() > 255)
            throw new BusinessException(400, "CANCELLATION_REASON_TOO_LONG", "Lý do hủy tối đa 255 ký tự.");
        for (var item : order.getItems().stream().sorted(Comparator.comparing(i -> i.getBookId())).toList()) {
            var book = books.lockById(item.getBookId()).orElseThrow(this::conflict);
            if (item.getQuantity() < 1 || book.getSoldQuantity() < item.getQuantity() || book.getStock() > Integer.MAX_VALUE - item.getQuantity())
                throw conflict();
            book.setStock(book.getStock() + (item.getQuantity()));
            book.setSoldQuantity(book.getSoldQuantity() - (item.getQuantity()));
        }
        if (order.getPromotionCode() != null) {
            var promotion = promotions.find(order.getPromotionCode(), true);
            if (promotion.getUsedCount() < 1) throw conflict();
            promotion.setUsedCount(promotion.getUsedCount() - 1);
        }
        order.setStatus("CANCELLED");
        var history = new OrderStatusHistory();
        history.setOrderId(id);
        history.setStatus("CANCELLED");
        history.setChangedBy(accountId);
        history.setChangedAt(Instant.now());
        history.setNote(trimmedReason);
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
        }, sorted).map(o -> new OrderRow(o.getId(), o.getCode(), o.getReceiverName(), o.getTotal(), o.getStatus(), o.getPaymentStatus(),
                o.getPaymentMethod(), o.getCreatedAt())));
    }

    @Transactional(readOnly = true)
    public OrderDetail adminDetail(Long id) {
        return adminResponse(orders.findById(id).orElseThrow(this::notFound));
    }

    @Transactional
    public OrderDetail transition(Long id, Long adminId, OrderStatusRequest request) {
        var order = orders.lockById(id).orElseThrow(this::notFound);
        if (order.getStatus().equals(request.targetStatus()))
            return adminResponse(order);
        if (!order.getStatus().equals(request.expectedStatus()))
            throw conflict();
        boolean cancel = "CANCELLED".equals(request.targetStatus());
        if (!cancel && "SEPAY".equals(order.getPaymentMethod()) && !"PAID".equals(order.getPaymentStatus()))
            throw conflict();
        boolean allowed = switch (order.getStatus()) {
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
            if (!"UNPAID".equals(order.getPaymentStatus()))
                throw conflict();
            for (var item : order.getItems().stream().sorted(Comparator.comparing(i -> i.getBookId())).toList()) {
                var book = books.lockById(item.getBookId()).orElseThrow(this::conflict);
                if (item.getQuantity() < 1 || book.getSoldQuantity() < item.getQuantity() ||
                        book.getStock() > Integer.MAX_VALUE - item.getQuantity())
                    throw conflict();
                book.setStock(book.getStock() + (item.getQuantity()));
                book.setSoldQuantity(book.getSoldQuantity() - (item.getQuantity()));
            }
            if (order.getPromotionCode() != null) {
                var promotion = promotions.find(order.getPromotionCode(), true);
                if (promotion.getUsedCount() < 1)
                    throw conflict();
                promotion.setUsedCount(promotion.getUsedCount() - 1);
            }
        }
        order.setStatus(request.targetStatus());
        var changedAt = Instant.now();
        if ("DELIVERED".equals(order.getStatus())) {
            order.setCompletedAt(changedAt);
            if ("COD".equals(order.getPaymentMethod())) {
                order.setPaymentStatus("PAID");
                order.setPaidAt(changedAt);
            }
        }
        var history = new OrderStatusHistory();
        history.setOrderId(id);
        history.setStatus(order.getStatus());
        history.setChangedBy(adminId);
        history.setChangedAt(changedAt);
        history.setNote(cancel ? reason : null);
        histories.saveAndFlush(history);
        return adminResponse(order);
    }

    private OrderDetail adminResponse(Order order) {
        var history = histories.findByOrderIdOrderByChangedAtAscIdAsc(order.getId());
        var names = new HashMap<Long, String>();
        accounts.findAllById(history.stream().map(h -> h.getChangedBy()).filter(Objects::nonNull).distinct().toList())
                .forEach(a -> names.put(a.getId(), a.getFullName()));
        return new OrderDetail(response(order), order.getEmail(), order.getReceiverPhone(), order.getShippingAddress(), order.getNote(),
                history.stream()
                        .map(h -> new OrderHistoryRow(h.getStatus(), h.getChangedBy(), names.get(h.getChangedBy()), h.getChangedAt(),
                                h.getNote())).toList());
    }

    private BusinessException notFound() {
        return new BusinessException(404, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
    }

    private BusinessException conflict() {
        return new BusinessException(409, "ORDER_CONFLICT",
                "Đơn hàng hoặc bộ đếm tồn kho đã thay đổi. Vui lòng tải lại.");
    }

    private OrderResponse response(Order o) {
        return new OrderResponse(o.getId(), o.getCode(), o.getReceiverName(), o.getReceiverPhone(), o.getShippingAddress(), o.getNote(),
                o.getItems().stream().mapToInt(i -> i.getQuantity()).sum(),
                o.getSubtotal(), o.getDiscountAmount(), o.getShippingFee(), o.getTotal(), o.getStatus(), o.getPaymentStatus(), o.getPaymentMethod(),
                o.getCreatedAt(), o.getItems().stream()
                .map(i -> new OrderItemResponse(i.getBookId(), i.getBookTitle(), i.getUnitPrice(), i.getQuantity(), i.getLineTotal())).toList());
    }
}
