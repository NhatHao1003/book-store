package com.bookstore.repository;

import com.bookstore.entity.CartMergeReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface CartMergeReceiptRepository extends JpaRepository<CartMergeReceipt, String> {
    boolean existsByAccountId(Long accountId);

    @Modifying
    @Query(value = "INSERT INTO cart_merge_receipts(merge_key,account_id,request_hash,result,created_at) VALUES (:key,:accountId,:hash,:result,:createdAt)", nativeQuery = true)
    void insert(@Param("key") String key, @Param("accountId") Long accountId, @Param("hash") String hash,
                @Param("result") String result, @Param("createdAt") LocalDateTime createdAt);
}
