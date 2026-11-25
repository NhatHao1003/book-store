package com.bookstore.controller;

import com.bookstore.service.CartService;
import com.bookstore.dto.ApiDtos.*;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
public class PromotionController {
    private final CartService cart;

    public PromotionController(CartService c) {
        cart = c;
    }

    @PostMapping("/api/promotions/validate")
    public PromotionResponse apply(Authentication auth, @Valid @RequestBody PromotionRequest r) {
        return cart.apply((Long) auth.getPrincipal(), r.code());
    }
}
