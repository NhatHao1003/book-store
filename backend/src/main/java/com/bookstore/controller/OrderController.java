package com.bookstore.controller;

import com.bookstore.service.*;
import com.bookstore.dto.ApiDtos.*;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;

import java.net.URI;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orders;

    private final CartService cart;

    public OrderController(OrderService o, CartService c) {
        orders = o;
        cart = c;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> place(Authentication auth, HttpSession s,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                               @Valid @RequestBody CheckoutRequest r) {
        synchronized (s) {
            var result = orders.place((Long) auth.getPrincipal(), key, cart.quantities(s), r);
            // Transaction has committed before session is cleared. On rollback, cart is retained.
            if (result.created())
                cart.clear(s);
            var order = result.order();
            return ResponseEntity.created(URI.create("/api/orders/" + order.id())).body(order);
        }
    }

    @GetMapping("/{id}")
    public OrderResponse detail(Authentication auth, @PathVariable Long id) {
        return orders.detail(id, (Long) auth.getPrincipal());
    }
}
