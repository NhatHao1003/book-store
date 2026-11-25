package com.bookstore.service;

import com.bookstore.dto.ApiDtos.*;
import com.bookstore.repository.BookRepository;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.exception.BusinessException;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.util.*;
import java.math.BigDecimal;

@Service
@Transactional(readOnly = true)
public class CartService {
    private final BookRepository books;

    private final CatalogMapper mapper;

    private final PromotionService promotions;

    private final BigDecimal fee, threshold;

    public CartService(BookRepository b, CatalogMapper m, PromotionService p,
                       @Value("${app.shipping.fee}") BigDecimal fee,
                       @Value("${app.shipping.free-threshold}") BigDecimal threshold) {
        books = b;
        mapper = m;
        promotions = p;
        this.fee = fee;
        this.threshold = threshold;
    }

    @SuppressWarnings("unchecked")
    public Map<Integer, Integer> quantities(HttpSession session) {
        var map = (Map<Integer, Integer>) session.getAttribute("cart");
        return map == null ? new TreeMap<>() : new TreeMap<>(map);
    }

    public BigDecimal shipping(BigDecimal subtotal) {
        return subtotal.compareTo(threshold) >= 0 ? BigDecimal.ZERO : fee;
    }

    public CartResponse get(HttpSession session) {
        var items = new ArrayList<CartItemResponse>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int count = 0;
        var quantities = quantities(session);
        var missing = new ArrayList<Integer>();
        for (var entry : quantities.entrySet()) {
            var book = books.findById(entry.getKey()).orElse(null);
            if (book == null) {
                missing.add(entry.getKey());
                continue;
            }
            var line = book.price.multiply(BigDecimal.valueOf(entry.getValue()));
            items.add(new CartItemResponse(mapper.book(book), entry.getValue(), line,
                    "ACTIVE".equals(book.status) && book.stock >= entry.getValue()));
            subtotal = subtotal.add(line);
            count += entry.getValue();
        }
        if (!missing.isEmpty()) {
            missing.forEach(quantities::remove);
            session.setAttribute("cart", quantities);
        }
        BigDecimal discount = BigDecimal.ZERO;
        String code = (String) session.getAttribute("promotionCode");
        if (code != null)
            try {
                discount = promotions.discount(promotions.find(code, false), subtotal);
            } catch (BusinessException e) {
                session.removeAttribute("promotionCode");
                code = null;
            }
        BigDecimal shipping = count == 0 ? BigDecimal.ZERO : shipping(subtotal);
        return new CartResponse(items, count, subtotal, shipping, discount, subtotal.add(shipping).subtract(discount),
                code, threshold);
    }

    public CartResponse change(HttpSession session, Integer id, int quantity, boolean add) {
        var book = books.findById(id).filter(b -> "ACTIVE".equals(b.status))
                .orElseThrow(() -> new BusinessException(404, "BOOK_UNAVAILABLE", "Sách không khả dụng."));
        var map = quantities(session);
        int next = (add ? map.getOrDefault(id, 0) : 0) + quantity;
        if (next < 1 || next > 999 || next > book.stock)
            throw new BusinessException(409, "INSUFFICIENT_STOCK",
                    "Số lượng vượt tồn kho. Hiện còn " + book.stock + " cuốn.");
        if (!map.containsKey(id) && map.size() >= 100)
            throw new BusinessException(400, "CART_LIMIT", "Giỏ hàng tối đa 100 đầu sách.");
        map.put(id, next);
        session.setAttribute("cart", map);
        return get(session);
    }

    public CartResponse remove(HttpSession session, Integer id) {
        var map = quantities(session);
        map.remove(id);
        session.setAttribute("cart", map);
        return get(session);
    }

    public PromotionResponse apply(HttpSession session, String code) {
        var cart = get(session);
        if (cart.count() == 0)
            throw new BusinessException(400, "EMPTY_CART", "Giỏ hàng đang trống.");
        var p = promotions.find(code, false);
        var discount = promotions.discount(p, cart.subtotal());
        session.setAttribute("promotionCode", p.code);
        return new PromotionResponse(true, discount, "Đã áp dụng mã giảm giá.", get(session));
    }

    public void clear(HttpSession session) {
        session.removeAttribute("cart");
        session.removeAttribute("promotionCode");
    }
}
