package com.bookstore.controller;

import com.bookstore.service.CartService;
import com.bookstore.dto.ApiDtos.*;
import com.bookstore.dto.CartDtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import com.bookstore.tracking.*;
import com.bookstore.exception.BusinessException;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService cart;

    private final TrackingService tracking;

    private final VisitorIdentity visitors;

    public CartController(CartService cart, TrackingService tracking, VisitorIdentity visitors) {
        this.cart = cart;
        this.tracking = tracking;
        this.visitors = visitors;
    }

    @GetMapping
    public CartResponse get(Authentication auth) {
        return cart.get((Long) auth.getPrincipal());
    }

    @PostMapping("/items")
    public CartResponse add(Authentication auth, @Valid @RequestBody CartItemRequest r,
                            HttpServletRequest request, HttpServletResponse response) {
        var result = cart.change((Long) auth.getPrincipal(), r.bookId(), r.quantity(), true);
        recordAdd(r.bookId(), request, response, auth);
        return result;
    }

    @PutMapping("/items/{id}")
    public CartResponse update(Authentication auth, @PathVariable Integer id, @Valid @RequestBody QuantityRequest r) {
        return cart.change((Long) auth.getPrincipal(), id, r.quantity(), false);
    }

    @DeleteMapping("/items/{id}")
    public CartResponse remove(Authentication auth, @PathVariable Integer id) {
        return cart.remove((Long) auth.getPrincipal(), id);
    }

    @DeleteMapping("/promotion")
    public CartResponse removePromotion(Authentication auth) {
        return cart.removePromotion((Long) auth.getPrincipal());
    }

    @PostMapping("/guest/preview")
    public CartResponse preview(@Valid @RequestBody Preview r) {
        return cart.preview(r.items());
    }

    @PostMapping("/guest/items")
    public CartResponse guestAdd(Authentication auth, @Valid @RequestBody GuestAdd r,
                                 HttpServletRequest request, HttpServletResponse response) {
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Long)
            throw new BusinessException(409, "ALREADY_AUTHENTICATED", "Vui lòng sử dụng giỏ tài khoản.");
        var result = cart.guestAdd(r.items(), r.bookId(), r.quantity());
        recordAdd(r.bookId(), request, response, null);
        return result;
    }

    @PostMapping("/merge")
    public MergeResponse merge(Authentication auth, @Valid @RequestBody Merge r) {
        try {
            return cart.merge((Long) auth.getPrincipal(), r.mergeKey(), r.items());
        } catch (DataIntegrityViolationException e) {
            // A competing merge key insert rolled back; retry outside that failed transaction.
            return cart.merge((Long) auth.getPrincipal(), r.mergeKey(), r.items());
        }
    }

    private void recordAdd(Integer bookId, HttpServletRequest request, HttpServletResponse response,
                           Authentication auth) {
        if (tracking.enabled())
            tracking.recordServer(ActivityEventType.CART_ADD, visitors.resolve(request, response, auth), bookId, null);
    }
}
