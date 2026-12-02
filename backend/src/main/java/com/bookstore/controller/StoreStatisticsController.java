package com.bookstore.controller;

import com.bookstore.dto.StoreStatisticsDtos;
import com.bookstore.service.StoreStatisticsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/statistics")
public class StoreStatisticsController {
    private final StoreStatisticsService service;
    public StoreStatisticsController(StoreStatisticsService service) { this.service = service; }

    @GetMapping
    public ResponseEntity<StoreStatisticsDtos.Dashboard> dashboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "5") int top) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.dashboard(from, to, top));
    }
}
