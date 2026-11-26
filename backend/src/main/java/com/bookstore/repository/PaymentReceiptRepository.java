package com.bookstore.repository;

import com.bookstore.entity.PaymentReceipt;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;

public interface PaymentReceiptRepository extends JpaRepository<PaymentReceipt, Long> {
    @Modifying
    @Query(value = """
            INSERT INTO payment_receipts(provider_transaction_id,payment_code,account_number,gateway,
                transfer_type,amount,reference_code,received_at,processing_status)
            VALUES (:id,:code,:account,:gateway,:direction,:amount,:reference,CURRENT_TIMESTAMP,'RECEIVED')
            ON DUPLICATE KEY UPDATE provider_transaction_id=provider_transaction_id
            """, nativeQuery = true)
    void insertIfAbsent(@Param("id") Long id, @Param("code") String code, @Param("account") String account,
                        @Param("gateway") String gateway, @Param("direction") String direction,
                        @Param("amount") BigDecimal amount, @Param("reference") String reference);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentReceipt r where r.providerTransactionId=:id")
    Optional<PaymentReceipt> lockByProviderTransactionId(@Param("id") Long id);
}
