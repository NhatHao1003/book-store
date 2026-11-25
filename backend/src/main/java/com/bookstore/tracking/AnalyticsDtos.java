package com.bookstore.tracking;

import java.time.LocalDate;
import java.util.List;

public final class AnalyticsDtos {
    private AnalyticsDtos() {}
    public record Summary(long activeVisitors, long bookViews, long searches, long cartAdds,
                          long ordersCreated, long chatMessages, long recommendationClicks) {}
    public record Daily(LocalDate day, long bookViews, long searches, long chatMessages) {}
    public record TopBook(Integer bookId, String title, long views) {}
    public record TopQuery(String query, String searchMode, long total) {}
    public record WeightedAction(ActivityEventType eventType, int weight, long count, long score) {}
    public record Engagement(String policyVersion, long totalScore, List<WeightedAction> actions) {}
    public record Dashboard(LocalDate from, LocalDate to, String timezone, Summary summary, List<Daily> daily,
                            List<TopBook> topBooks, List<TopQuery> topQueries, Engagement engagement) {}
}
