package com.bookstore.controller;

import com.bookstore.service.CartService;
import com.bookstore.dto.ApiDtos.*;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import com.bookstore.tracking.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService cart;
    private final TrackingService tracking;
    private final VisitorIdentity visitors;

    public CartController(CartService c, TrackingService tracking, VisitorIdentity visitors) {
        cart = c;
        this.tracking = tracking;
        this.visitors = visitors;
    }

    @GetMapping
    public CartResponse get(HttpSession s) {
        synchronized (s) {
            return cart.get(s);
        }
    }

    @PostMapping("/items")
    public CartResponse add(HttpSession s, @Valid @RequestBody CartItemRequest r,
            HttpServletRequest request, HttpServletResponse response, Authentication auth) {
        CartResponse result;
        synchronized (s) {
            result = cart.change(s, r.bookId(), r.quantity(), true);
        }
        if (tracking.enabled())
            tracking.recordServer(ActivityEventType.CART_ADD, visitors.resolve(request, response, auth), r.bookId(), null);
        return result;
    }

    @PutMapping("/items/{id}")
    public CartResponse update(HttpSession s, @PathVariable Integer id, @Valid @RequestBody QuantityRequest r) {
        synchronized (s) {
            return cart.change(s, id, r.quantity(), false);
        }
    }

    @DeleteMapping("/items/{id}")
    public CartResponse remove(HttpSession s, @PathVariable Integer id) {
        synchronized (s) {
            return cart.remove(s, id);
        }
    }

    @DeleteMapping("/promotion")
    public CartResponse removePromotion(HttpSession s) {
        synchronized (s) {
            s.removeAttribute("promotionCode");
            return cart.get(s);
        }
    }
}
