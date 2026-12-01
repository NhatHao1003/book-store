package com.bookstore.repository;

import com.bookstore.entity.OrderStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, Long> {
    java.util.List<OrderStatusHistory> findByOrderIdOrderByChangedAtAscIdAsc(Long orderId);

    boolean existsByChangedBy(Long changedBy);
}
