package com.bookstore.payment;

import com.bookstore.exception.BusinessException;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.PaymentReceiptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Objects;

import static com.bookstore.payment.SePayDtos.*;

@Service
public class SePayService {
    private final SePayProperties properties;
    private final OrderRepository orders;
    private final PaymentReceiptRepository receipts;

    public SePayService(SePayProperties properties, OrderRepository orders, PaymentReceiptRepository receipts) {
        this.properties = properties;
        this.orders = orders;
        this.receipts = receipts;
    }

    public void verifyWebhook(String authorization) {
        String key = properties.getWebhookApiKey();
        if (key == null || key.isBlank() || authorization == null || !MessageDigest.isEqual(
                ("Apikey " + key).getBytes(StandardCharsets.UTF_8), authorization.getBytes(StandardCharsets.UTF_8)))
            throw new BusinessException(401, "INVALID_WEBHOOK_KEY", "Webhook không được xác thực.");
        if (!properties.webhookConfigured())
            throw new BusinessException(503, "SEPAY_NOT_CONFIGURED", "Chưa cấu hình tài khoản nhận tiền.");
    }

    @Transactional(readOnly = true)
    public TransferInfo transferInfo(Long orderId, Long accountId) {
        var order = orders.findByIdAndAccountId(orderId, accountId)
                .orElseThrow(() -> new BusinessException(404, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        if (!properties.isEnabled() || !properties.configured())
            throw new BusinessException(503, "SEPAY_DISABLED", "Thanh toán chuyển khoản đang tạm dừng.");

        if (!"SEPAY".equals(order.getPaymentMethod()) || !"UNPAID".equals(order.getPaymentStatus())
                || "CANCELLED".equals(order.getStatus()))
            throw new BusinessException(409, "ORDER_NOT_PAYABLE", "Đơn hàng không còn chờ chuyển khoản.");

        if (order.getTotal().signum() <= 0 || order.getTotal().stripTrailingZeros().scale() > 0)
            throw new BusinessException(409, "INVALID_PAYMENT_AMOUNT", "Số tiền thanh toán không hợp lệ.");

        String code = "ECO" + order.getId();

        String receivingAccount = properties.getVirtualAccount().isBlank()
                ? properties.getAccountNumber() : properties.getVirtualAccount();

        String qr = UriComponentsBuilder.fromUriString("https://vietqr.app/img")
                .queryParam("acc", receivingAccount).queryParam("bank", properties.getBankCode())
                .queryParam("amount", order.getTotal().toBigIntegerExact().toString()).queryParam("des", code)
                .build().encode().toUriString();

        return new TransferInfo(qr, properties.getBankCode(), receivingAccount,
                properties.getAccountName(), code, order.getTotal());
    }

    @Transactional
    public void receive(WebhookRequest request) {
        // SePay's send-test payload uses id=0; acknowledge without touching live orders.
        if (request.id() == 0)
            return;
        receipts.insertIfAbsent(request.id(), request.code(), request.accountNumber(), request.gateway(),
                request.transferType(), request.transferAmount(), request.referenceCode());
        var receipt = receipts.lockByProviderTransactionId(request.id()).orElseThrow();
        if (!"RECEIVED".equals(receipt.getProcessingStatus())) {
            boolean retryUnrecognized = "REVIEW_REQUIRED".equals(receipt.getProcessingStatus())
                    && "UNRECOGNIZED_PAYMENT_CODE".equals(receipt.getReason())
                    && Objects.equals(receipt.getPaymentCode(), request.code())
                    && Objects.equals(receipt.getAccountNumber(), request.accountNumber())
                    && Objects.equals(receipt.getGateway(), request.gateway())
                    && Objects.equals(receipt.getTransferType(), request.transferType())
                    && Objects.equals(receipt.getReferenceCode(), request.referenceCode())
                    && receipt.getAmount().compareTo(request.transferAmount()) == 0;
            if (!retryUnrecognized)
                return;
        }
        receipt.setProcessingStatus("REVIEW_REQUIRED");
        receipt.setReason(null);
        if (!"in".equals(request.transferType())) {
            receipt.setProcessingStatus("IGNORED");
            receipt.setReason("OUTGOING_TRANSFER");
            return;
        }
        if (!properties.getAccountNumber().equals(request.accountNumber())
                || !properties.getGateway().equals(request.gateway())) {
            receipt.setReason("RECEIVING_ACCOUNT_MISMATCH");
            return;
        }
        if (!properties.getVirtualAccount().isBlank()
                && !Objects.equals(properties.getVirtualAccount(), request.subAccount())) {
            receipt.setReason("RECEIVING_VA_MISMATCH");
            return;
        }
        Long orderId;
        try {
            String code = request.code();
            // shortcut: a missing SePay code accepts only an exact ECO<id> memo; configure extraction for bank-added text.
            if (code == null || code.isBlank())
                code = request.content() == null ? "" : request.content().trim();
            if (!code.matches("ECO[1-9][0-9]{0,18}"))
                throw new NumberFormatException();
            orderId = Long.parseLong(code.substring(3));
        } catch (NumberFormatException e) {
            receipt.setReason("UNRECOGNIZED_PAYMENT_CODE");
            return;
        }
        var order = orders.lockById(orderId).orElse(null);
        if (order == null) {
            receipt.setReason("ORDER_NOT_FOUND");
            return;
        }
        receipt.setOrderId(order.getId());
        if (!"SEPAY".equals(order.getPaymentMethod()) || !"UNPAID".equals(order.getPaymentStatus())
                || "CANCELLED".equals(order.getStatus())) {
            receipt.setReason("ORDER_NOT_PAYABLE");
            return;
        }
        if (request.transferAmount().signum() <= 0 || request.transferAmount().stripTrailingZeros().scale() > 0
                || request.transferAmount().compareTo(order.getTotal()) != 0) {
            receipt.setReason("AMOUNT_MISMATCH");
            return;
        }
        order.setPaymentStatus("PAID");
        order.setPaidAt(Instant.now());
        receipt.setProcessingStatus("APPLIED");
    }
}
