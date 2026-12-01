package com.bookstore.controller;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.service.AdminAccountService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/accounts")
public class AdminAccountController {
    private final AdminAccountService accounts;
    public AdminAccountController(AdminAccountService accounts) { this.accounts=accounts; }
    @GetMapping public PageResponse<AccountRow> list(@RequestParam(required=false) String q,@RequestParam(required=false) String status,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return accounts.list(q,status,AdminDtos.pageable(page,size));
    }
    @PutMapping("/{id}/status") public AccountRow setStatus(@PathVariable Long id,@Valid @RequestBody StatusRequest request) {
        return accounts.setStatus(id,request.status());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        Long actorId = auth != null && auth.getPrincipal() instanceof Long principalId ? principalId : null;
        accounts.delete(id, actorId);
        return ResponseEntity.noContent().build();
    }
}
