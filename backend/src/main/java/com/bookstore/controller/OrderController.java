package com.bookstore.controller;

import com.bookstore.service.*;
import com.bookstore.dto.ApiDtos.*;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.bookstore.tracking.*;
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
    private final TrackingService tracking;
    private final VisitorIdentity visitors;

    public OrderController(OrderService o, CartService c, TrackingService tracking, VisitorIdentity visitors) {
        orders = o;
        cart = c;
        this.tracking = tracking;
        this.visitors = visitors;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> place(Authentication auth, HttpSession s,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                               @Valid @RequestBody CheckoutRequest r,
                                               HttpServletRequest request, HttpServletResponse response) {
        OrderService.Placement result;
        synchronized (s) {
            result = orders.place((Long) auth.getPrincipal(), key, cart.quantities(s), r);
            // Transaction has committed before session is cleared. On rollback, cart is retained.
            if (result.created())
                cart.clear(s);
        }
        var order = result.order();
        if (result.created() && tracking.enabled())
            tracking.recordServer(ActivityEventType.ORDER_CREATED, visitors.resolve(request, response, auth), null, order.id());
        return ResponseEntity.created(URI.create("/api/orders/" + order.id())).body(order);
    }

    @GetMapping
    public java.util.List<OrderResponse> list(Authentication auth) {
        return orders.userOrders((Long) auth.getPrincipal());
    }

    @GetMapping("/{id}")
    public OrderResponse detail(Authentication auth, @PathVariable Long id) {
        return orders.detail(id, (Long) auth.getPrincipal());
    }

    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(Authentication auth, @PathVariable Long id,
                                @RequestBody(required = false) java.util.Map<String, String> body) {
        String reason = body != null ? body.get("reason") : null;
        return orders.cancelUserOrder(id, (Long) auth.getPrincipal(), reason);
    }
}
