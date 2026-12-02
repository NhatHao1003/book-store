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
import java.time.LocalDateTime;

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

    public Map<Long, Integer> quantities(Cart cart) {
        var quantities = new TreeMap<Long, Integer>();
        cart.getItems().forEach(item -> quantities.put(item.getBookId(), item.getQuantity()));
        return quantities;
    }

    private Map<Long, Integer> quantities(List<Item> items) {
        var quantities = new TreeMap<Long, Integer>();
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

    public CartResponse guestAdd(List<Item> items, Long bookId, int quantity) {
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
        return calculate(quantities(cart), cart.getPromotionCode());
    }

    private CartResponse calculate(Map<Long, Integer> quantities, String promotionCode) {
        var items = new ArrayList<CartItemResponse>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int count = 0;
        for (var entry : quantities.entrySet()) {
            var book = books.findById(entry.getKey()).orElse(null);
            if (book == null)
                continue;
            var line = book.getPrice().multiply(BigDecimal.valueOf(entry.getValue()));
            items.add(new CartItemResponse(mapper.book(book), entry.getValue(), line,
                    "ACTIVE".equals(book.getStatus()) && book.getStock() >= entry.getValue()));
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
        accounts.lockById(accountId).filter(a -> "ACTIVE".equals(a.getStatus())).orElseThrow(
                () -> new BusinessException(401, "UNAUTHENTICATED", "Vui lòng đăng nhập lại."));
        return carts.findByAccountId(accountId).orElseGet(() -> {
            var cart = new Cart();
            cart.setAccountId(accountId);
            return carts.saveAndFlush(cart);
        });
    }

    @Transactional
    public CartResponse change(Long accountId, Long bookId, int quantity, boolean add) {
        var cart = lockCart(accountId);
        var quantities = quantities(cart);
        validateChange(quantities, bookId, quantity, add);
        setQuantity(cart, bookId, quantities.get(bookId));
        cart.setUpdatedAt(LocalDateTime.now());
        carts.flush();
        return response(cart);
    }

    private void validateChange(Map<Long, Integer> quantities, Long bookId, int quantity, boolean add) {
        if (bookId == null || bookId < 1 || quantity < 1 || quantity > 999)
            invalid();
        var book = books.findById(bookId).filter(b -> "ACTIVE".equals(b.getStatus())).orElseThrow(
                () -> new BusinessException(404, "BOOK_UNAVAILABLE", "Sách không khả dụng."));
        int next = (add ? quantities.getOrDefault(bookId, 0) : 0) + quantity;
        if (next > 999 || next > book.getStock())
            throw new BusinessException(409, "INSUFFICIENT_STOCK",
                    "Số lượng vượt tồn kho. Hiện còn " + book.getStock() + " cuốn.");
        if (!quantities.containsKey(bookId) && quantities.size() >= 100)
            throw new BusinessException(400, "CART_LIMIT", "Giỏ hàng tối đa 100 đầu sách.");
        quantities.put(bookId, next);
    }

    private void setQuantity(Cart cart, long bookId, int quantity) {
        var item = cart.getItems().stream().filter(i -> i.getBookId() == bookId).findFirst().orElse(null);
        if (item == null) {
            item = new CartItem();
            item.setCart(cart);
            item.setBookId(bookId);
            cart.getItems().add(item);
        }
        item.setQuantity(quantity);
    }

    @Transactional
    public CartResponse remove(Long accountId, Long bookId) {
        var cart = lockCart(accountId);
        cart.getItems().removeIf(i -> i.getBookId().equals(bookId));
        cart.setUpdatedAt(LocalDateTime.now());
        return response(cart);
    }

    @Transactional
    public PromotionResponse apply(Long accountId, String code) {
        var cart = lockCart(accountId);
        var current = response(cart);
        if (current.count() == 0)
            throw new BusinessException(400, "EMPTY_CART", "Giỏ hàng đang trống.");
        var promotion = promotions.find(code, true);
        var discount = promotions.discount(promotion, current.subtotal());
        cart.setPromotionCode(promotion.getCode());
        return new PromotionResponse(true, discount, "Đã áp dụng mã giảm giá.", response(cart));
    }

    @Transactional
    public CartResponse removePromotion(Long accountId) {
        var cart = lockCart(accountId);
        cart.setPromotionCode(null);
        return response(cart);
    }

    public void clear(Cart cart) {
        cart.getItems().clear();
        cart.setPromotionCode(null);
        cart.setUpdatedAt(LocalDateTime.now());
    }

    @Transactional
    public MergeResponse merge(Long accountId, String mergeKey, List<Item> items) {
        var incoming = quantities(items);
        String key = UUID.fromString(mergeKey).toString();
        String hash = hash(incoming);
        var cart = lockCart(accountId);
        var previous = receipts.findById(key).orElse(null);
        if (previous != null) {
            if (!previous.getAccountId().equals(accountId) || !previous.getRequestHash().equals(hash))
                throw new BusinessException(409, "CART_MERGE_CONFLICT",
                        "Yêu cầu gộp giỏ không khớp. Vui lòng tải lại.");
            try {
                var summary = json.readValue(previous.getResult(), MergeSummary.class);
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
            String reason = book == null || !"ACTIVE".equals(book.getStatus()) ? "BOOK_UNAVAILABLE"
                    : next > book.getStock() ? "INSUFFICIENT_STOCK"
                      : next > 999 ? "QUANTITY_LIMIT"
                        : !current.containsKey(entry.getKey()) && current.size() >= 100 ? "CART_LIMIT" : null;
            if (reason != null) {
                skipped.add(
                        new SkippedItem(entry.getKey(), book == null ? null : book.getTitle(), entry.getValue(), reason));
            } else {
                setQuantity(cart, entry.getKey(), next);
                current.put(entry.getKey(), next);
                merged++;
            }
        }
        cart.setUpdatedAt(LocalDateTime.now());
        var receipt = new CartMergeReceipt();
        receipt.setMergeKey(key);
        receipt.setAccountId(accountId);
        receipt.setRequestHash(hash);
        receipt.setCreatedAt(LocalDateTime.now());
        try {
            receipt.setResult(json.writeValueAsString(new MergeSummary(merged, skipped)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot record cart merge", e);
        }
        receipts.insert(receipt.getMergeKey(), receipt.getAccountId(), receipt.getRequestHash(), receipt.getResult(), receipt.getCreatedAt());
        carts.flush();
        return new MergeResponse(response(cart), key, merged, skipped);
    }

    private String hash(Map<Long, Integer> quantities) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(quantities.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
