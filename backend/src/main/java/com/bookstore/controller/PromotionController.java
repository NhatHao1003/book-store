package com.bookstore.controller;

import com.bookstore.service.CartService;
import com.bookstore.dto.ApiDtos.*;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
public class PromotionController {
    private final CartService cart;

    public PromotionController(CartService c) {
        cart = c;
    }

    @PostMapping("/api/promotions/validate")
    public PromotionResponse apply(HttpSession s, @Valid @RequestBody PromotionRequest r) {
        synchronized (s) {
            return cart.apply(s, r.code());
        }
    }
}
