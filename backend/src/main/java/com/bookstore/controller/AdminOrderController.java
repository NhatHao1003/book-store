package com.bookstore.controller;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/orders")
public class AdminOrderController {

    private final OrderService orders;

    public AdminOrderController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping public PageResponse<OrderRow> list(@RequestParam(required=false) String q,@RequestParam(required=false) String status,
            @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return orders.adminList(q,status,from,to,AdminDtos.pageable(page,size));
    }
    @GetMapping("/{id}")
    public OrderDetail detail(@PathVariable Long id) {
        return orders.adminDetail(id);
    }

    @PutMapping("/{id}/status")
    public OrderDetail transition(@PathVariable Long id,Authentication auth,@Valid @RequestBody OrderStatusRequest request) {
        return orders.transition(id,(Long)auth.getPrincipal(),request);
    }
}
