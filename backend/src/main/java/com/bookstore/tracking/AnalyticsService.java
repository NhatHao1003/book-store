package com.bookstore.tracking;

import com.bookstore.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static com.bookstore.tracking.AnalyticsDtos.*;
import static com.bookstore.tracking.ActivityEventType.*;

@Service
public class AnalyticsService {
    public static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");
    private final ActivityEventRepository events;

    public AnalyticsService(ActivityEventRepository events) {
        this.events = events;
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(LocalDate from, LocalDate to) {
        if (to == null) to = LocalDate.now(ZONE);
        if (from == null) from = to.minusDays(6);
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= 90)
            throw new BusinessException(400, "INVALID_DATE_RANGE", "Chọn khoảng ngày hợp lệ, tối đa 90 ngày.");
        var start = from.atStartOfDay(ZONE).toInstant();
        var end = to.plusDays(1).atStartOfDay(ZONE).toInstant();
        var totals = new EnumMap<ActivityEventType, Long>(ActivityEventType.class);
        events.totals(start, end).forEach(r -> totals.put(ActivityEventType.valueOf(r.getEventType()), r.getTotal()));
        var summary = new Summary(events.visitors(start, end), totals.getOrDefault(BOOK_VIEW, 0L), totals.getOrDefault(SEARCH_SUBMITTED, 0L), totals.getOrDefault(CART_ADD, 0L), totals.getOrDefault(ORDER_CREATED, 0L), totals.getOrDefault(CHAT_MESSAGE, 0L), totals.getOrDefault(RECOMMENDATION_CLICK, 0L));
        Map<String, Long> counts = new HashMap<>();
        events.daily(start, end).forEach(r -> counts.put(r.getEventDay() + ":" + r.getEventType(), r.getTotal()));
        List<Daily> daily = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1))
            daily.add(new Daily(day, counts.getOrDefault(day + ":BOOK_VIEW", 0L), counts.getOrDefault(day + ":SEARCH_SUBMITTED", 0L), counts.getOrDefault(day + ":CHAT_MESSAGE", 0L)));
        var actions = Arrays.stream(ActivityEventType.values()).map(type -> {
            long count = totals.getOrDefault(type, 0L);
            return new WeightedAction(type, type.weight(), count, count * type.weight());
        }).toList();
        var engagement = new Engagement("v1", actions.stream().mapToLong(WeightedAction::score).sum(), actions);
        return new Dashboard(from, to, ZONE.getId(), summary, daily, events.topBooks(start, end).stream().map(r -> new TopBook(r.getBookId(), r.getTitle(), r.getViews())).toList(), events.topQueries(start, end).stream().map(r -> new TopQuery(r.getQuery(), r.getSearchMode(), r.getTotal())).toList(), engagement);
    }
}
