package com.bookstore.payment;

import com.bookstore.entity.Order;
import com.bookstore.entity.PaymentReceipt;
import com.bookstore.exception.BusinessException;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.PaymentReceiptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SePayServiceTest {
    final SePayProperties properties = new SePayProperties();
    final OrderRepository orders = mock(OrderRepository.class);
    final PaymentReceiptRepository receipts = mock(PaymentReceiptRepository.class);
    SePayService service;
    Order order;
    PaymentReceipt receipt;

    @BeforeEach
    void setup() {
        properties.setEnabled(true);
        properties.setWebhookApiKey("test-webhook-key");
        properties.setBankCode("VCB");
        properties.setGateway("Vietcombank");
        properties.setAccountNumber("123456789");
        properties.setAccountName("ECO BOOK");
        service = new SePayService(properties, orders, receipts);
        order = new Order();
        order.id = 42L;
        order.accountId = 7L;
        order.total = new BigDecimal("130000.00");
        order.paymentMethod = "SEPAY";
        order.paymentStatus = "UNPAID";
        order.status = "PENDING";
        receipt = new PaymentReceipt();
        receipt.processingStatus = "RECEIVED";
        when(orders.lockById(42L)).thenReturn(Optional.of(order));
        when(orders.findByIdAndAccountId(42L, 7L)).thenReturn(Optional.of(order));
        when(receipts.lockByProviderTransactionId(100L)).thenReturn(Optional.of(receipt));
    }

    SePayDtos.WebhookRequest payment(String account, String code, String direction, String amount) {
        return new SePayDtos.WebhookRequest(100L, "Vietcombank", account, code, "payment", direction,
                new BigDecimal(amount), "BANK-100", null);
    }

    @Test
    void configurationRequiresCredentialsOnlyWhenEnabled() {
        var empty = new SePayProperties();
        assertDoesNotThrow(empty::validate);
        empty.setEnabled(true);
        assertThrows(IllegalStateException.class, empty::validate);
        assertDoesNotThrow(properties::validate);
    }

    @Test
    void authenticatesOnlyTheConfiguredApiKey() {
        service.verifyWebhook("Apikey test-webhook-key");
        for (String header : new String[]{null, "", "Apikey wrong", "Bearer test-webhook-key"})
            assertEquals(401, assertThrows(BusinessException.class, () -> service.verifyWebhook(header)).status);
        properties.setWebhookApiKey("");
        assertThrows(BusinessException.class, () -> service.verifyWebhook("Apikey "));
    }

    @Test
    void qrUsesStoredTotalAndOnlyOwnersCanReadIt() {
        var info = service.transferInfo(42L, 7L);
        assertEquals("ECO42", info.transferContent());
        assertEquals("123456789", info.accountNumber());
        assertTrue(info.qrUrl().contains("amount=130000"));
        assertTrue(info.qrUrl().contains("des=ECO42"));
        assertEquals(404, assertThrows(BusinessException.class, () -> service.transferInfo(42L, 8L)).status);
        order.status = "CANCELLED";
        assertThrows(BusinessException.class, () -> service.transferInfo(42L, 7L));
    }

    @Test
    void appliesExactPaymentOnceAndStillReceivesWhenNewPaymentsDisabled() {
        properties.setEnabled(false);
        var event = payment("123456789", "ECO42", "in", "130000");
        service.receive(event);
        assertEquals("PAID", order.paymentStatus);
        assertEquals("PENDING", order.status);
        assertNotNull(order.paidAt);
        assertEquals("APPLIED", receipt.processingStatus);
        var paidAt = order.paidAt;
        service.receive(event);
        assertEquals(paidAt, order.paidAt);
        assertThrows(BusinessException.class, () -> service.transferInfo(42L, 7L));
    }

    @Test
    void recordsMismatchesWithoutMarkingPaid() {
        for (var event : new SePayDtos.WebhookRequest[]{
                payment("other", "ECO42", "in", "130000"),
                payment("123456789", null, "in", "130000"),
                payment("123456789", "ECO9223372036854775808", "in", "130000"),
                payment("123456789", "ECO42", "in", "129999"),
                payment("123456789", "ECO42", "in", "130001")}) {
            receipt.processingStatus = "RECEIVED";
            service.receive(event);
            assertEquals("UNPAID", order.paymentStatus);
            assertEquals("REVIEW_REQUIRED", receipt.processingStatus);
        }
    }

    @Test
    void ignoresOutgoingAndReviewsCancelledOrAlreadyPaidOrders() {
        service.receive(payment("123456789", "ECO42", "out", "130000"));
        assertEquals("IGNORED", receipt.processingStatus);
        receipt.processingStatus = "RECEIVED";
        order.status = "CANCELLED";
        service.receive(payment("123456789", "ECO42", "in", "130000"));
        assertEquals("CANCELLED", order.status);
        assertEquals("UNPAID", order.paymentStatus);
        assertEquals("REVIEW_REQUIRED", receipt.processingStatus);
        receipt.processingStatus = "RECEIVED";
        order.status = "PENDING";
        order.paymentStatus = "PAID";
        service.receive(payment("123456789", "ECO42", "in", "130000"));
        assertEquals("REVIEW_REQUIRED", receipt.processingStatus);
    }

    @Test
    void disabledPaymentsStillAcceptOldTransfersWithoutQrDisplaySettings() {
        properties.setEnabled(false);
        properties.setBankCode("");
        properties.setAccountName("");
        assertDoesNotThrow(() -> service.verifyWebhook("Apikey test-webhook-key"));
        service.receive(payment("123456789", "ECO42", "in", "130000"));
        assertEquals("PAID", order.paymentStatus);
    }

    @Test
    void bidvQrUsesVirtualAccountWhileWebhookChecksMainAccountAndVa() throws Exception {
        var binder = new org.springframework.boot.context.properties.bind.Binder(
                new org.springframework.boot.context.properties.source.MapConfigurationPropertySource(
                        java.util.Map.of("app.payments.sepay.virtual-account", "96247ECOBOOK")));
        binder.bind("app.payments.sepay", org.springframework.boot.context.properties.bind.Bindable.ofInstance(properties));
        properties.setBankCode("BIDV");
        properties.setGateway("BIDV");
        var info = service.transferInfo(42L, 7L);
        assertEquals("96247ECOBOOK", info.accountNumber());
        assertTrue(info.qrUrl().contains("acc=96247ECOBOOK"));
        assertEquals("123456789", properties.getAccountNumber());
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        String event = """
                {"id":100,"gateway":"BIDV","accountNumber":"123456789","subAccount":"96247OTHER",
                 "code":"ECO42","content":"ECO42","transferType":"in","transferAmount":130000,"referenceCode":"BANK"}
                """;
        service.receive(mapper.readValue(event, SePayDtos.WebhookRequest.class));
        assertEquals("UNPAID", order.paymentStatus);
        assertEquals("REVIEW_REQUIRED", receipt.processingStatus);
        receipt.processingStatus = "RECEIVED";
        service.receive(mapper.readValue(event.replace("96247OTHER", "96247ECOBOOK"), SePayDtos.WebhookRequest.class));
        assertEquals("PAID", order.paymentStatus);
        assertEquals("APPLIED", receipt.processingStatus);
    }

    @Test
    void usesExactTransferMemoWhenSePayCodeIsMissing() {
        service.receive(new SePayDtos.WebhookRequest(100L, "Vietcombank", "123456789", null, " ECO42 ", "in",
                new BigDecimal("130000"), "BANK-100", null));
        assertEquals("PAID", order.paymentStatus);
        assertEquals("APPLIED", receipt.processingStatus);
        assertEquals(42L, receipt.orderId);
    }

    @Test
    void neverGuessesOrderFromAmbiguousOrPartialTransferMemo() {
        for (String memo : new String[]{"XECO42", "ECO42 ECO43", "ECO420X", "payment ECO42"}) {
            receipt.processingStatus = "RECEIVED";
            service.receive(new SePayDtos.WebhookRequest(100L, "Vietcombank", "123456789", null, memo, "in",
                    new BigDecimal("130000"), "BANK-100", null));
            assertEquals("UNPAID", order.paymentStatus);
            assertEquals("UNRECOGNIZED_PAYMENT_CODE", receipt.reason);
        }
    }

    @Test
    void probeCannotChangeLiveOrders() {
        service.receive(new SePayDtos.WebhookRequest(0L, "Vietcombank", "123456789", "ECO42", "probe", "in",
                new BigDecimal("130000"), "", null));
        verifyNoInteractions(orders, receipts);
    }
}
