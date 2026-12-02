package com.bookstore.controller;

import com.bookstore.exception.BusinessException;
import com.bookstore.dto.SePayDtos;
import com.bookstore.service.SePayService;
import jakarta.validation.Valid;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
public class SePayController {
    private final SePayService service;

    public SePayController(SePayService service) {
        this.service = service;
    }

    @GetMapping("/api/orders/{id}/sepay-payment")
    public ResponseEntity<SePayDtos.TransferInfo> transfer(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.transferInfo(id, (Long) auth.getPrincipal()));
    }

    @PostMapping("/api/payments/sepay/ipn")
    public ResponseEntity<Map<String, Boolean>> receive(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody SePayDtos.WebhookRequest request) {
        service.verifyWebhook(authorization);
        try {
            service.receive(request);
        } catch (DataAccessException e) {
            throw new BusinessException(503, "PAYMENT_STORAGE_UNAVAILABLE", "Vui lòng gửi lại webhook.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("success", true));
    }
}
