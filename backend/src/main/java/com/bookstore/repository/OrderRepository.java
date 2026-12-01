package com.bookstore.repository;

import com.bookstore.entity.Order;
import org.springframework.data.jpa.repository.*;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id=:id")
    Optional<Order> lockById(Long id);
    @EntityGraph(attributePaths = "items")
    Optional<Order> findByAccountIdAndRequestKey(Long accountId, String requestKey);

    @EntityGraph(attributePaths = "items")
    Optional<Order> findByIdAndAccountId(Long id, Long accountId);

    @EntityGraph(attributePaths = "items")
    java.util.List<Order> findByAccountIdOrderByCreatedAtDescIdDesc(Long accountId);

    boolean existsByPromotionCode(String promotionCode);

    boolean existsByAccountId(Long accountId);
}
