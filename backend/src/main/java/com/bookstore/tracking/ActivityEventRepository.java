package com.bookstore.tracking;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ActivityEventRepository extends JpaRepository<ActivityEvent, Long> {
    interface InterestRow {
        Integer getBookId();
        Integer getCategoryId();
        Integer getAuthorId();
        Integer getWeight();
    }

    interface CountRow { String getEventType(); long getTotal(); }
    interface DailyRow { String getEventDay(); String getEventType(); long getTotal(); }
    interface BookRow { Integer getBookId(); String getTitle(); long getViews(); }
    interface QueryRow { String getQuery(); String getSearchMode(); long getTotal(); }
    interface CountRow {
        String getEventType();

        long getTotal();
    }

    interface DailyRow {
        String getEventDay();

        String getEventType();

        long getTotal();
    }

    interface BookRow {
        Integer getBookId();

        String getTitle();

        long getViews();
    }

    interface QueryRow {
        String getQuery();

        String getSearchMode();

        long getTotal();
    }

    @Query(value = "SELECT event_type AS eventType, COUNT(*) AS total FROM activity_events WHERE created_at >= :start AND created_at < :end GROUP BY event_type", nativeQuery = true)
    List<CountRow> totals(@Param("start") Instant start, @Param("end") Instant end);

    @Query(value = "SELECT COUNT(DISTINCT visitor_id) FROM activity_events WHERE created_at >= :start AND created_at < :end", nativeQuery = true)
    long visitors(@Param("start") Instant start, @Param("end") Instant end);

    @Query(value = "SELECT CAST(CAST(TIMESTAMPADD(HOUR, 7, created_at) AS DATE) AS CHAR(10)) AS eventDay, event_type AS eventType, COUNT(*) AS total FROM activity_events WHERE created_at >= :start AND created_at < :end AND event_type IN ('BOOK_VIEW','SEARCH_SUBMITTED','CHAT_MESSAGE') GROUP BY eventDay, event_type ORDER BY eventDay, event_type", nativeQuery = true)
    List<DailyRow> daily(@Param("start") Instant start, @Param("end") Instant end);

    @Query(value = "SELECT e.book_id AS bookId, COALESCE(b.title, 'Sách đã xóa') AS title, COUNT(*) AS views FROM activity_events e LEFT JOIN books b ON b.id = e.book_id WHERE e.created_at >= :start AND e.created_at < :end AND e.event_type = 'BOOK_VIEW' GROUP BY e.book_id, b.title ORDER BY views DESC, e.book_id ASC LIMIT 10", nativeQuery = true)
    List<BookRow> topBooks(@Param("start") Instant start, @Param("end") Instant end);

    @Query(value = "SELECT MIN(search_query) AS query, search_mode AS searchMode, COUNT(*) AS total FROM activity_events WHERE created_at >= :start AND created_at < :end AND event_type = 'SEARCH_SUBMITTED' GROUP BY search_query, search_mode ORDER BY total DESC, query ASC, search_mode ASC LIMIT 10", nativeQuery = true)
    List<QueryRow> topQueries(@Param("start") Instant start, @Param("end") Instant end);

    @Query(value = """
            SELECT b.id AS bookId, b.category_id AS categoryId, b.author_id AS authorId,
                   MAX(CASE WHEN e.event_type = 'CART_ADD' THEN 3 ELSE 1 END) AS weight
            FROM activity_events e
            JOIN books b ON b.id = e.book_id
            WHERE e.account_id = :accountId
              AND e.created_at >= :start AND e.created_at < :end
              AND e.event_type IN ('BOOK_VIEW', 'CART_ADD')
            GROUP BY b.id, b.category_id, b.author_id
            ORDER BY MAX(e.created_at) DESC, b.id ASC
            LIMIT 100
            """, nativeQuery = true)
    List<InterestRow> recentBookInterests(@Param("accountId") Long accountId,
                                          @Param("start") Instant start, @Param("end") Instant end);

    @Modifying @Query("delete from ActivityEvent e where e.createdAt < :cutoff")
    @Modifying
    @Query("delete from ActivityEvent e where e.createdAt < :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
