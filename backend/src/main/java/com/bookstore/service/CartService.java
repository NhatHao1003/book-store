package com.bookstore.service;

import com.bookstore.dto.ApiDtos.*;
import com.bookstore.dto.CartDtos.*;
import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.exception.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.util.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;

@Service
@Transactional(readOnly = true)
public class CartService {
    private final BookRepository books;

    private final CatalogMapper mapper;

    private final PromotionService promotions;

    private final AccountRepository accounts;

    private final CartRepository carts;

    private final CartMergeReceiptRepository receipts;

    private final ObjectMapper json;

    private final BigDecimal fee, threshold;

    public CartService(BookRepository books, CatalogMapper mapper, PromotionService promotions,
                       AccountRepository accounts, CartRepository carts, CartMergeReceiptRepository receipts,
                       ObjectMapper json,
                       @Value("${app.shipping.fee}") BigDecimal fee,
                       @Value("${app.shipping.free-threshold}") BigDecimal threshold) {
        this.books = books;
        this.mapper = mapper;
        this.promotions = promotions;
        this.accounts = accounts;
        this.carts = carts;
        this.receipts = receipts;
        this.json = json;
        this.fee = fee;
        this.threshold = threshold;
    }

    public BigDecimal shipping(BigDecimal subtotal) {
        return subtotal.compareTo(threshold) >= 0 ? BigDecimal.ZERO : fee;
    }

    public Map<Integer, Integer> quantities(Cart cart) {
        var quantities = new TreeMap<Integer, Integer>();
        cart.items.forEach(item -> quantities.put(item.bookId, item.quantity));
        return quantities;
    }

    private Map<Integer, Integer> quantities(List<Item> items) {
        var quantities = new TreeMap<Integer, Integer>();
        if (items == null || items.size() > 100)
            invalid();
        for (var item : items) {
            if (item == null || item.bookId() == null || item.bookId() < 1 || item.quantity() < 1 ||
                    item.quantity() > 999
                    || quantities.putIfAbsent(item.bookId(), item.quantity()) != null)
                invalid();
        }
        return quantities;
    }

    private void invalid() {
        throw new BusinessException(400, "INVALID_CART", "Dữ liệu giỏ hàng không hợp lệ.");
    }

    public CartResponse preview(List<Item> items) {
        return calculate(quantities(items), null);
    }

    public CartResponse guestAdd(List<Item> items, Integer bookId, int quantity) {
        var quantities = quantities(items);
        validateChange(quantities, bookId, quantity, true);
        return calculate(quantities, null);
    }

    public CartResponse get(Long accountId) {
        return carts.findByAccountId(accountId).map(this::response).orElseGet(() -> calculate(Map.of(), null));
    }

    public List<AvailableVoucher> availableVouchers(Long accountId) {
        var current=carts.findByAccountId(accountId)
                .map(c -> calculate(quantities(c),null)).orElseGet(() -> calculate(Map.of(),null));
        return promotions.available(current.subtotal(),!current.items().isEmpty());
    }

    private CartResponse response(Cart cart) {
        return calculate(quantities(cart), cart.promotionCode);
    }

    private CartResponse calculate(Map<Integer, Integer> quantities, String promotionCode) {
        var items = new ArrayList<CartItemResponse>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int count = 0;
        for (var entry : quantities.entrySet()) {
            var book = books.findById(entry.getKey()).orElse(null);
            if (book == null)
                continue;
            var line = book.price.multiply(BigDecimal.valueOf(entry.getValue()));
            items.add(new CartItemResponse(mapper.book(book), entry.getValue(), line,
                    "ACTIVE".equals(book.status) && book.stock >= entry.getValue()));
            subtotal = subtotal.add(line);
            count += entry.getValue();
        }
        BigDecimal discount = BigDecimal.ZERO;
        String code = promotionCode;
        if (code != null) {
            try {
                discount = promotions.discount(promotions.find(code, false), subtotal);
            } catch (BusinessException e) {
                code = null;
            }
        }
        var shipping = count == 0 ? BigDecimal.ZERO : shipping(subtotal);
        return new CartResponse(items, count, subtotal, shipping, discount, subtotal.add(shipping).subtract(discount),
                code, threshold);
    }

    // Every account mutation, including checkout, locks the same account before its cart/books.
    @Transactional
    public Cart lockCart(Long accountId) {
        accounts.lockById(accountId).filter(a -> "ACTIVE".equals(a.status)).orElseThrow(
                () -> new BusinessException(401, "UNAUTHENTICATED", "Vui lòng đăng nhập lại."));
        return carts.findByAccountId(accountId).orElseGet(() -> {
            var cart = new Cart();
            cart.accountId = accountId;
            return carts.saveAndFlush(cart);
        });
    }

    @Transactional
    public CartResponse change(Long accountId, Integer bookId, int quantity, boolean add) {
        var cart = lockCart(accountId);
        var quantities = quantities(cart);
        validateChange(quantities, bookId, quantity, add);
        setQuantity(cart, bookId, quantities.get(bookId));
        cart.updatedAt = Instant.now();
        carts.flush();
        return response(cart);
    }

    private void validateChange(Map<Integer, Integer> quantities, Integer bookId, int quantity, boolean add) {
        if (bookId == null || bookId < 1 || quantity < 1 || quantity > 999)
            invalid();
        var book = books.findById(bookId).filter(b -> "ACTIVE".equals(b.status)).orElseThrow(
                () -> new BusinessException(404, "BOOK_UNAVAILABLE", "Sách không khả dụng."));
        int next = (add ? quantities.getOrDefault(bookId, 0) : 0) + quantity;
        if (next > 999 || next > book.stock)
            throw new BusinessException(409, "INSUFFICIENT_STOCK",
                    "Số lượng vượt tồn kho. Hiện còn " + book.stock + " cuốn.");
        if (!quantities.containsKey(bookId) && quantities.size() >= 100)
            throw new BusinessException(400, "CART_LIMIT", "Giỏ hàng tối đa 100 đầu sách.");
        quantities.put(bookId, next);
    }

    private void setQuantity(Cart cart, int bookId, int quantity) {
        var item = cart.items.stream().filter(i -> i.bookId == bookId).findFirst().orElse(null);
        if (item == null) {
            item = new CartItem();
            item.cart = cart;
            item.bookId = bookId;
            cart.items.add(item);
        }
        item.quantity = quantity;
    }

    @Transactional
    public CartResponse remove(Long accountId, Integer bookId) {
        var cart = lockCart(accountId);
        cart.items.removeIf(i -> i.bookId.equals(bookId));
        cart.updatedAt = Instant.now();
        return response(cart);
    }

    @Transactional
    public PromotionResponse apply(Long accountId, String code) {
        var cart = lockCart(accountId);
        var current = response(cart);
        if (current.count() == 0)
            throw new BusinessException(400, "EMPTY_CART", "Giỏ hàng đang trống.");
        var promotion = promotions.find(code, false);
        var discount = promotions.discount(promotion, current.subtotal());
        cart.promotionCode = promotion.code;
        return new PromotionResponse(true, discount, "Đã áp dụng mã giảm giá.", response(cart));
    }

    @Transactional
    public CartResponse removePromotion(Long accountId) {
        var cart = lockCart(accountId);
        cart.promotionCode = null;
        return response(cart);
    }

    public void clear(Cart cart) {
        cart.items.clear();
        cart.promotionCode = null;
        cart.updatedAt = Instant.now();
    }

    @Transactional
    public MergeResponse merge(Long accountId, String mergeKey, List<Item> items) {
        var incoming = quantities(items);
        String key = UUID.fromString(mergeKey).toString();
        String hash = hash(incoming);
        var cart = lockCart(accountId);
        var previous = receipts.findById(key).orElse(null);
        if (previous != null) {
            if (!previous.accountId.equals(accountId) || !previous.requestHash.equals(hash))
                throw new BusinessException(409, "CART_MERGE_CONFLICT",
                        "Yêu cầu gộp giỏ không khớp. Vui lòng tải lại.");
            try {
                var summary = json.readValue(previous.result, MergeSummary.class);
                return new MergeResponse(response(cart), key, summary.mergedBookCount(), summary.skippedItems());
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Invalid cart merge receipt", e);
            }
        }
        var current = quantities(cart);
        var skipped = new ArrayList<SkippedItem>();
        int merged = 0;
        for (var entry : incoming.entrySet()) {
            var book = books.lockById(entry.getKey()).orElse(null);
            int next = current.getOrDefault(entry.getKey(), 0) + entry.getValue();
            String reason = book == null || !"ACTIVE".equals(book.status) ? "BOOK_UNAVAILABLE"
                    : next > book.stock ? "INSUFFICIENT_STOCK"
                      : next > 999 ? "QUANTITY_LIMIT"
                        : !current.containsKey(entry.getKey()) && current.size() >= 100 ? "CART_LIMIT" : null;
            if (reason != null) {
                skipped.add(
                        new SkippedItem(entry.getKey(), book == null ? null : book.title, entry.getValue(), reason));
            } else {
                setQuantity(cart, entry.getKey(), next);
                current.put(entry.getKey(), next);
                merged++;
            }
        }
        cart.updatedAt = Instant.now();
        var receipt = new CartMergeReceipt();
        receipt.mergeKey = key;
        receipt.accountId = accountId;
        receipt.requestHash = hash;
        receipt.createdAt = Instant.now();
        try {
            receipt.result = json.writeValueAsString(new MergeSummary(merged, skipped));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot record cart merge", e);
        }
        receipts.insert(receipt.mergeKey, receipt.accountId, receipt.requestHash, receipt.result, receipt.createdAt);
        carts.flush();
        return new MergeResponse(response(cart), key, merged, skipped);
    }

    private String hash(Map<Integer, Integer> quantities) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(quantities.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
