package com.bookstore.service;

import com.bookstore.exception.BusinessException;
import com.bookstore.repository.StoreStatisticsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static com.bookstore.dto.StoreStatisticsDtos.*;

@Service
public class StoreStatisticsService {
    private final StoreStatisticsRepository repository;
    public StoreStatisticsService(StoreStatisticsRepository repository) { this.repository = repository; }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Dashboard dashboard(LocalDate from, LocalDate to, int top) {
        if (to == null) to = LocalDate.now();
        if (from == null) from = to.minusDays(29);
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > 366 || from.getYear() < 1001 || to.getYear() > 9998)
            throw new BusinessException(400, "INVALID_DATE_RANGE", "Chọn khoảng ngày hợp lệ, tối đa 366 ngày.");
        if (top != 5 && top != 10)
            throw new BusinessException(400, "INVALID_TOP_LIMIT", "Chọn top 5 hoặc top 10 sách.");
        var start = from.atStartOfDay();
        var end = to.plusDays(1).atStartOfDay();
        var previousFrom = from.minusDays(days);
        var previousTo = from.minusDays(1);
        var byDay = new HashMap<LocalDate, Daily>();
        repository.daily(start, end).forEach(day -> byDay.put(day.day(), day));
        var daily = new ArrayList<Daily>();
        for (var day = from; !day.isAfter(to); day = day.plusDays(1))
            daily.add(byDay.getOrDefault(day, new Daily(day, BigDecimal.ZERO, 0)));
        return new Dashboard(from, to, "LOCAL", previousFrom, previousTo,
                repository.summary(start, end), repository.summary(previousFrom.atStartOfDay(), start),
                daily, repository.topBooks(start, end, top), repository.orders(start, end), repository.payments(start, end),
                repository.overduePendingOrders(LocalDateTime.now().minus(Duration.ofHours(48))), repository.dataQuality());
    }
}
