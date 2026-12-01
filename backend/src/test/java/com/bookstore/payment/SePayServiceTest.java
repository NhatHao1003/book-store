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
        order.setId(42L);
        order.setAccountId(7L);
        order.setTotal(new BigDecimal("130000.00"));
        order.setPaymentMethod("SEPAY");
        order.setPaymentStatus("UNPAID");
        order.setStatus("PENDING");
        receipt = new PaymentReceipt();
        receipt.setProcessingStatus("RECEIVED");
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
        order.setStatus("CANCELLED");
        assertThrows(BusinessException.class, () -> service.transferInfo(42L, 7L));
    }

    @Test
    void appliesExactPaymentOnceAndStillReceivesWhenNewPaymentsDisabled() {
        properties.setEnabled(false);
        var event = payment("123456789", "ECO42", "in", "130000");
        service.receive(event);
        assertEquals("PAID", order.getPaymentStatus());
        assertEquals("PENDING", order.getStatus());
        assertNotNull(order.getPaidAt());
        assertEquals("APPLIED", receipt.getProcessingStatus());
        var paidAt = order.getPaidAt();
        service.receive(event);
        assertEquals(paidAt, order.getPaidAt());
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
            receipt.setProcessingStatus("RECEIVED");
            service.receive(event);
            assertEquals("UNPAID", order.getPaymentStatus());
            assertEquals("REVIEW_REQUIRED", receipt.getProcessingStatus());
        }
    }

    @Test
    void ignoresOutgoingAndReviewsCancelledOrAlreadyPaidOrders() {
        service.receive(payment("123456789", "ECO42", "out", "130000"));
        assertEquals("IGNORED", receipt.getProcessingStatus());
        receipt.setProcessingStatus("RECEIVED");
        order.setStatus("CANCELLED");
        service.receive(payment("123456789", "ECO42", "in", "130000"));
        assertEquals("CANCELLED", order.getStatus());
        assertEquals("UNPAID", order.getPaymentStatus());
        assertEquals("REVIEW_REQUIRED", receipt.getProcessingStatus());
        receipt.setProcessingStatus("RECEIVED");
        order.setStatus("PENDING");
        order.setPaymentStatus("PAID");
        service.receive(payment("123456789", "ECO42", "in", "130000"));
        assertEquals("REVIEW_REQUIRED", receipt.getProcessingStatus());
    }

    @Test
    void disabledPaymentsStillAcceptOldTransfersWithoutQrDisplaySettings() {
        properties.setEnabled(false);
        properties.setBankCode("");
        properties.setAccountName("");
        assertDoesNotThrow(() -> service.verifyWebhook("Apikey test-webhook-key"));
        service.receive(payment("123456789", "ECO42", "in", "130000"));
        assertEquals("PAID", order.getPaymentStatus());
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
        assertEquals("UNPAID", order.getPaymentStatus());
        assertEquals("REVIEW_REQUIRED", receipt.getProcessingStatus());
        receipt.setProcessingStatus("RECEIVED");
        service.receive(mapper.readValue(event.replace("96247OTHER", "96247ECOBOOK"), SePayDtos.WebhookRequest.class));
        assertEquals("PAID", order.getPaymentStatus());
        assertEquals("APPLIED", receipt.getProcessingStatus());
    }

    @Test
    void usesExactTransferMemoWhenSePayCodeIsMissing() {
        service.receive(new SePayDtos.WebhookRequest(100L, "Vietcombank", "123456789", null, " ECO42 ", "in",
                new BigDecimal("130000"), "BANK-100", null));
        assertEquals("PAID", order.getPaymentStatus());
        assertEquals("APPLIED", receipt.getProcessingStatus());
        assertEquals(42L, receipt.getOrderId());
    }

    @Test
    void neverGuessesOrderFromAmbiguousOrPartialTransferMemo() {
        for (String memo : new String[]{"XECO42", "ECO42 ECO43", "ECO420X", "payment ECO42"}) {
            receipt.setProcessingStatus("RECEIVED");
            service.receive(new SePayDtos.WebhookRequest(100L, "Vietcombank", "123456789", null, memo, "in",
                    new BigDecimal("130000"), "BANK-100", null));
            assertEquals("UNPAID", order.getPaymentStatus());
            assertEquals("UNRECOGNIZED_PAYMENT_CODE", receipt.getReason());
        }
    }

    @Test
    void probeCannotChangeLiveOrders() {
        service.receive(new SePayDtos.WebhookRequest(0L, "Vietcombank", "123456789", "ECO42", "probe", "in",
                new BigDecimal("130000"), "", null));
        verifyNoInteractions(orders, receipts);
    }
}
