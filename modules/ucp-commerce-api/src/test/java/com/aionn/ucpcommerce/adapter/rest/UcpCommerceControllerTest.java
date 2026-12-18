package com.aionn.ucpcommerce.adapter.rest;

import com.aionn.contracts.port.catalog.CatalogQueryPort;
import com.aionn.contracts.port.catalog.PricingQueryPort;
import com.aionn.contracts.port.identity.AddressLookupPort;
import com.aionn.contracts.port.identity.AgentCredentialPort;
import com.aionn.contracts.port.identity.UserRoleQueryPort;
import com.aionn.contracts.port.ordering.CartOperationsPort;
import com.aionn.contracts.port.ordering.CheckoutQuotePort;
import com.aionn.contracts.port.ordering.OrderPlacementPort;
import com.aionn.contracts.port.ordering.OrderSnapshotQueryPort;
import com.aionn.contracts.port.payment.PaymentInitiatePort;
import com.aionn.ucpcommerce.adapter.rest.UcpCommerceController.CancelPendingPaymentRequest;
import com.aionn.ucpcommerce.adapter.rest.UcpCommerceController.CartVoucherRequest;
import com.aionn.ucpcommerce.adapter.rest.UcpCommerceController.CartVouchersRequest;
import com.aionn.ucpcommerce.adapter.rest.UcpCommerceController.UcpPaymentRequest;
import com.aionn.ucpcommerce.adapter.rest.UcpCommerceController.UcpRedirectPaymentRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UcpCommerceControllerTest {

    @Mock
    private CatalogQueryPort catalogQueryPort;
    @Mock
    private PricingQueryPort pricingQueryPort;
    @Mock
    private CartOperationsPort cartOperationsPort;
    @Mock
    private CheckoutQuotePort checkoutQuotePort;
    @Mock
    private OrderPlacementPort orderPlacementPort;
    @Mock
    private OrderSnapshotQueryPort orderSnapshotQueryPort;
    @Mock
    private AddressLookupPort addressLookupPort;
    @Mock
    private AgentCredentialPort agentCredentialPort;
    @Mock
    private UserRoleQueryPort userRoleQueryPort;
    @Mock
    private PaymentInitiatePort paymentInitiatePort;

    private UcpCommerceController controller;

    @BeforeEach
    void setUp() {
        controller = new UcpCommerceController(
                catalogQueryPort, pricingQueryPort, cartOperationsPort, checkoutQuotePort,
                orderPlacementPort, orderSnapshotQueryPort, addressLookupPort, agentCredentialPort,
                userRoleQueryPort, paymentInitiatePort);
    }

    private static CartOperationsPort.CartSnapshot snapshot() {
        Instant now = Instant.parse("2026-08-05T10:00:00Z");
        return new CartOperationsPort.CartSnapshot(
                "cart-1", "user-1", Map.of("sku-1", 1), "SAVE10", null, null, now, now);
    }

    @Test
    void applyCartVoucherDelegatesToCartPort() {
        CartOperationsPort.CartSnapshot snapshot = snapshot();
        when(cartOperationsPort.applyVoucher("cart-1", "user-1", "SAVE10")).thenReturn(snapshot);

        CartOperationsPort.CartSnapshot result = controller.applyCartVoucher(
                "cart-1", new CartVoucherRequest("user-1", "SAVE10"));

        assertThat(result).isSameAs(snapshot);
        verify(cartOperationsPort).applyVoucher("cart-1", "user-1", "SAVE10");
    }

    @Test
    void applyCartVouchersDelegatesToCartPort() {
        CartOperationsPort.CartSnapshot snapshot = snapshot();
        List<String> codes = List.of("SAVE10", "SHIPFREE");
        when(cartOperationsPort.applyVoucherCodes("cart-1", "user-1", codes)).thenReturn(snapshot);

        CartOperationsPort.CartSnapshot result = controller.applyCartVouchers(
                "cart-1", new CartVouchersRequest("user-1", codes));

        assertThat(result).isSameAs(snapshot);
        verify(cartOperationsPort).applyVoucherCodes("cart-1", "user-1", codes);
    }

    @Test
    void initiatePaymentDelegatesAllFieldsToPaymentPort() {
        PaymentInitiatePort.TokenInitResult result = new PaymentInitiatePort.TokenInitResult(
                "pay-1", "REQUIRES_ACTION", false, "https://pay.example/redirect",
                "secret-1", null, null);
        when(paymentInitiatePort.initPaymentWithToken(
                "order-1", "user-1", "pm_123", "STRIPE", "idem-1", "https://shop/return"))
                .thenReturn(result);

        PaymentInitiatePort.TokenInitResult actual = controller.initiatePayment(
                new UcpPaymentRequest("order-1", "user-1", "pm_123", "STRIPE", "idem-1",
                        "https://shop/return"));

        assertThat(actual).isSameAs(result);
        verify(paymentInitiatePort).initPaymentWithToken(
                "order-1", "user-1", "pm_123", "STRIPE", "idem-1", "https://shop/return");
    }

    @Test
    void initiateRedirectPaymentDelegatesAllFieldsToPaymentPort() {
        PaymentInitiatePort.TokenInitResult result = new PaymentInitiatePort.TokenInitResult(
                "pay-vn-1", "INITIATED", false, "https://sandbox.vnpayment.vn/pay",
                null, null, null);
        when(paymentInitiatePort.initRedirectPayment(
                "order-1", "user-1", "VNPAY", "idem-1", "https://shop/return"))
                .thenReturn(result);

        PaymentInitiatePort.TokenInitResult actual = controller.initiateRedirectPayment(
                new UcpRedirectPaymentRequest("order-1", "user-1", "VNPAY", "idem-1", "https://shop/return"));

        assertThat(actual).isSameAs(result);
        verify(paymentInitiatePort).initRedirectPayment(
                "order-1", "user-1", "VNPAY", "idem-1", "https://shop/return");
    }

    @Test
    void syncPaymentDelegatesToPaymentPort() {
        PaymentInitiatePort.TokenInitResult result = new PaymentInitiatePort.TokenInitResult(
                "pay-1", "PAID", true, null, null, null, null);
        when(paymentInitiatePort.syncTokenPayment("pay-1", "user-1")).thenReturn(result);

        PaymentInitiatePort.TokenInitResult actual = controller.syncPayment("pay-1", "user-1");

        assertThat(actual).isSameAs(result);
        verify(paymentInitiatePort).syncTokenPayment("pay-1", "user-1");
    }

    @Test
    void cancelPendingPaymentsReturnsFailedCount() {
        when(paymentInitiatePort.cancelPendingForOrder(
                "order-1", "ORDER_CANCELLED", "Payment cancelled")).thenReturn(2);

        Map<String, Object> result = controller.cancelPendingPayments(
                new CancelPendingPaymentRequest("order-1", "ORDER_CANCELLED", "Payment cancelled"));

        assertThat(result).containsEntry("failed", 2);
        verify(paymentInitiatePort).cancelPendingForOrder(
                "order-1", "ORDER_CANCELLED", "Payment cancelled");
    }
}
