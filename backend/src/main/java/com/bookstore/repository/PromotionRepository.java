package com.bookstore.repository;

import com.bookstore.entity.Promotion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;

import java.util.Optional;

public interface PromotionRepository extends JpaRepository<Promotion, Long>, JpaSpecificationExecutor<Promotion> {
    Optional<Promotion> findByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Promotion p where p.code=:code")
    Optional<Promotion> lockByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Promotion p where p.id=:id")
    Optional<Promotion> lockById(Long id);

    @Query("select p from Promotion p where p.active=true and p.startAt<=:now and p.endAt>:now")
    java.util.List<Promotion> findAvailable(java.time.LocalDateTime now);
}
