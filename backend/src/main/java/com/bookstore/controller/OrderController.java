package com.bookstore.controller;

import com.bookstore.service.*;
import com.bookstore.dto.ApiDtos.*;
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

    private final TrackingService tracking;

    private final VisitorIdentity visitors;

    public OrderController(OrderService o, TrackingService tracking, VisitorIdentity visitors) {
        orders = o;
        this.tracking = tracking;
        this.visitors = visitors;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> place(Authentication auth,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                               @Valid @RequestBody CheckoutRequest r,
                                               HttpServletRequest request, HttpServletResponse response) {
        var result = orders.place((Long) auth.getPrincipal(), key, r);
        var order = result.order();
        if (result.created() && tracking.enabled())
            tracking.recordServer(ActivityEventType.ORDER_CREATED, visitors.resolve(request, response, auth), null,
                    order.id());
        return ResponseEntity.created(URI.create("/api/orders/" + order.id())).body(order);
    }

    @GetMapping("/{id}")
    public OrderResponse detail(Authentication auth, @PathVariable Long id) {
        return orders.detail(id, (Long) auth.getPrincipal());
    }
}
