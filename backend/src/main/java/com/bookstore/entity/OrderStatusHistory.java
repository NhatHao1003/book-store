package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "order_status_history")
@Getter
@Setter
public class OrderStatusHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @Positive
    @Column(name = "order_id")
    private Long orderId;

    @NotBlank
    @Size(max = 32)
    @Column(length = 32)
    private String status;

    @Column(name = "changed_by")
    private Long changedBy;

    @NotNull
    @Column(name = "changed_at")
    private LocalDateTime changedAt;

    @Size(max = 255)
    private String note;
}
