package com.bookstore.payment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public class SePayDtos {
    public record TransferInfo(String qrUrl, String bankCode, String accountNumber, String accountName,
                               String transferContent, BigDecimal amount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WebhookRequest(@NotNull @PositiveOrZero Long id,
                                 @NotBlank @Size(max = 100) String gateway,
                                 @NotBlank @Size(max = 100) String accountNumber,
                                 @Size(max = 255) String code,
                                 @Size(max = 4000) String content,
                                 @NotNull @Pattern(regexp = "in|out") String transferType,
                                 @NotNull @DecimalMin("1") @Digits(integer = 13, fraction = 0) BigDecimal transferAmount,
                                 @Size(max = 255) String referenceCode,
                                 @Size(max = 100) String subAccount) {
    }
}
