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
        if (!"SEPAY".equals(order.paymentMethod) || !"UNPAID".equals(order.paymentStatus)
                || "CANCELLED".equals(order.status))
            throw new BusinessException(409, "ORDER_NOT_PAYABLE", "Đơn hàng không còn chờ chuyển khoản.");
        if (order.total.signum() <= 0 || order.total.stripTrailingZeros().scale() > 0)
            throw new BusinessException(409, "INVALID_PAYMENT_AMOUNT", "Số tiền thanh toán không hợp lệ.");
        String code = "ECO" + order.id;
        String receivingAccount = properties.getVirtualAccount().isBlank()
                ? properties.getAccountNumber() : properties.getVirtualAccount();
        String qr = UriComponentsBuilder.fromUriString("https://vietqr.app/img")
                .queryParam("acc", receivingAccount).queryParam("bank", properties.getBankCode())
                .queryParam("amount", order.total.toBigIntegerExact().toString()).queryParam("des", code)
                .build().encode().toUriString();
        return new TransferInfo(qr, properties.getBankCode(), receivingAccount,
                properties.getAccountName(), code, order.total);
    }

    @Transactional
    public void receive(WebhookRequest request) {
        // SePay's send-test payload uses id=0; acknowledge without touching live orders.
        if (request.id() == 0)
            return;
        receipts.insertIfAbsent(request.id(), request.code(), request.accountNumber(), request.gateway(),
                request.transferType(), request.transferAmount(), request.referenceCode());
        var receipt = receipts.lockByProviderTransactionId(request.id()).orElseThrow();
        if (!"RECEIVED".equals(receipt.processingStatus)) {
            boolean retryUnrecognized = "REVIEW_REQUIRED".equals(receipt.processingStatus)
                    && "UNRECOGNIZED_PAYMENT_CODE".equals(receipt.reason)
                    && Objects.equals(receipt.paymentCode, request.code())
                    && Objects.equals(receipt.accountNumber, request.accountNumber())
                    && Objects.equals(receipt.gateway, request.gateway())
                    && Objects.equals(receipt.transferType, request.transferType())
                    && Objects.equals(receipt.referenceCode, request.referenceCode())
                    && receipt.amount.compareTo(request.transferAmount()) == 0;
            if (!retryUnrecognized)
                return;
        }
        receipt.processingStatus = "REVIEW_REQUIRED";
        receipt.reason = null;
        if (!"in".equals(request.transferType())) {
            receipt.processingStatus = "IGNORED";
            receipt.reason = "OUTGOING_TRANSFER";
            return;
        }
        if (!properties.getAccountNumber().equals(request.accountNumber())
                || !properties.getGateway().equals(request.gateway())) {
            receipt.reason = "RECEIVING_ACCOUNT_MISMATCH";
            return;
        }
        if (!properties.getVirtualAccount().isBlank()
                && !Objects.equals(properties.getVirtualAccount(), request.subAccount())) {
            receipt.reason = "RECEIVING_VA_MISMATCH";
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
            receipt.reason = "UNRECOGNIZED_PAYMENT_CODE";
            return;
        }
        var order = orders.lockById(orderId).orElse(null);
        if (order == null) {
            receipt.reason = "ORDER_NOT_FOUND";
            return;
        }
        receipt.orderId = order.id;
        if (!"SEPAY".equals(order.paymentMethod) || !"UNPAID".equals(order.paymentStatus)
                || "CANCELLED".equals(order.status)) {
            receipt.reason = "ORDER_NOT_PAYABLE";
            return;
        }
        if (request.transferAmount().signum() <= 0 || request.transferAmount().stripTrailingZeros().scale() > 0
                || request.transferAmount().compareTo(order.total) != 0) {
            receipt.reason = "AMOUNT_MISMATCH";
            return;
        }
        order.paymentStatus = "PAID";
        order.paidAt = Instant.now();
        receipt.processingStatus = "APPLIED";
    }
}
