package com.aionn.ordering.application.service;

import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.CompensationTaskPort.Task;
import com.aionn.ordering.application.port.out.CompensationTaskPort.Type;
import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.application.port.out.PaymentGateway;
import com.aionn.ordering.application.port.out.ShippingGateway;
import com.aionn.ordering.application.port.out.StockReservationGateway;
import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.application.policy.CompensationRetryPolicy;
import com.aionn.ordering.domain.model.Order;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.contracts.port.promotion.FlashSaleQueryPort;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CompensationRetryServiceTest {

    private static final Instant NOW = Instant.parse("2026-08-05T10:00:00Z");
    private static final int MAX_ATTEMPTS = 10;

    private final CompensationTaskPort taskPort = mock(CompensationTaskPort.class);
    private final StockReservationGateway stockGateway = mock(StockReservationGateway.class);
    private final VoucherGateway voucherGateway = mock(VoucherGateway.class);
    private final PaymentGateway paymentGateway = mock(PaymentGateway.class);
    private final ShippingGateway shippingGateway = mock(ShippingGateway.class);
    private final OrderPersistencePort orderPersistencePort = mock(OrderPersistencePort.class);
    private final FlashSaleQueryPort flashSaleQueryPort = mock(FlashSaleQueryPort.class);
    private final CompensationRetryPolicy retryPolicy = mock(CompensationRetryPolicy.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final OrderService orderService = mock(OrderService.class);

    private final CompensationRetryService service =
            new CompensationRetryService(taskPort, stockGateway, voucherGateway, paymentGateway,
                    shippingGateway, orderPersistencePort, flashSaleQueryPort, retryPolicy, clock, orderService);

    {
        when(retryPolicy.maxAttempts()).thenReturn(MAX_ATTEMPTS);
    }

    @Test
    void ignoresATaskThatIsNoLongerPending() {
        when(taskPort.findById("missing")).thenReturn(Optional.empty());

        service.retry("missing");

        verifyNoInteractions(stockGateway, voucherGateway, flashSaleQueryPort);
        verify(taskPort, never()).markCompleted(anyString());
        verify(taskPort, never()).markFailed(anyString(), anyString(), any(), anyBoolean());
    }

    @Test
    void releasesTheReservationAndCompletesTheTask() {
        when(taskPort.findById("task-1")).thenReturn(Optional.of(new Task(
                "task-1", Type.RESERVATION_RELEASE, "res-1", "user-1", "order-1", "placement-aborted", 0)));

        service.retry("task-1");

        verify(stockGateway).release("res-1", "placement-aborted");
        verify(taskPort).markCompleted("task-1");
        verifyNoInteractions(voucherGateway);
    }

    @Test
    void releasesTheVoucherAndCompletesTheTask() {
        when(taskPort.findById("task-2")).thenReturn(Optional.of(new Task(
                "task-2", Type.VOUCHER_RELEASE, "voucher-1", "user-1", "order-1", "placement-aborted", 0)));

        service.retry("task-2");

        verify(voucherGateway).release("user-1", "order-1", "placement-aborted");
        verify(taskPort).markCompleted("task-2");
        verifyNoInteractions(stockGateway);
    }

    @Test
    void releasesTheFlashSaleAllocationAndCompletesTheTask() {
        when(taskPort.findById("task-flash-sale")).thenReturn(Optional.of(new Task(
                "task-flash-sale", Type.FLASH_SALE_RELEASE, "order-1", null, "order-1",
                "placement-aborted", 0)));

        service.retry("task-flash-sale");

        verify(flashSaleQueryPort).release("order-1");
        verify(taskPort).markCompleted("task-flash-sale");
        verifyNoInteractions(stockGateway, voucherGateway);
    }

    @Test
    void cancelsPendingPaymentAndCompletesTheTask() {
        when(taskPort.findById("task-payment-cancel")).thenReturn(Optional.of(new Task(
                "task-payment-cancel", Type.PAYMENT_CANCEL, "order-1", "user-1", "order-1",
                "PAYMENT_TIMEOUT: Payment timeout", 0)));

        service.retry("task-payment-cancel");

        verify(paymentGateway).cancelPendingForOrder("order-1", "ORDER_CANCELLED",
                "PAYMENT_TIMEOUT: Payment timeout");
        verify(taskPort).markCompleted("task-payment-cancel");
    }

    @Test
    void cancelsOpenShipmentsAndCompletesTheTask() {
        when(taskPort.findById("task-shipment-cancel")).thenReturn(Optional.of(new Task(
                "task-shipment-cancel", Type.SHIPMENT_CANCEL, "order-1", null, "order-1",
                "Payment timeout", 0)));

        service.retry("task-shipment-cancel");

        verify(shippingGateway).cancelOpenShipments("order-1", "Payment timeout");
        verify(taskPort).markCompleted("task-shipment-cancel");
    }

    @Test
    void createsReturnPickupAndCompletesTheTask() {
        when(taskPort.findById("return-pickup:return-1")).thenReturn(Optional.of(new Task(
                "return-pickup:return-1", Type.RETURN_PICKUP_CREATE, "return-1", "user-1",
                "order-1", "return-approved", 0)));

        service.retry("return-pickup:return-1");

        verify(shippingGateway).createReturnPickup("return-1");
        verify(taskPort).markCompleted("return-pickup:return-1");
    }

    @Test
    void commitsTheStockReservationAndCompletesTheTask() {
        when(taskPort.findById("task-commit")).thenReturn(Optional.of(new Task(
                "task-commit", Type.STOCK_COMMIT, "res-1", null, "order-1", "order-shipped", 0)));

        service.retry("task-commit");

        verify(stockGateway).commit("res-1");
        verify(taskPort).markCompleted("task-commit");
    }

    @Test
    void retriesShipmentRegistrationAndCompletesTheTask() {
        when(taskPort.findById("task-shipment")).thenReturn(Optional.of(new Task(
                "task-shipment", Type.SHIPMENT_REGISTER, "order-1", null, "order-1",
                "auto-register", 0)));

        service.retry("task-shipment");

        verify(orderService).retryShipmentRegistration("order-1");
        verify(taskPort).markCompleted("task-shipment");
    }

    @Test
    void refundsTheCapturedPaymentAndCompletesTheTask() {
        Order order = mock(Order.class);
        when(order.getTotalAmount()).thenReturn(Money.of(120000, "VND"));
        when(order.getCurrency()).thenReturn("VND");
        when(order.getOrderId()).thenReturn("order-1");
        when(orderPersistencePort.findById("order-1")).thenReturn(Optional.of(order));
        when(taskPort.findById("task-refund")).thenReturn(Optional.of(new Task(
                "task-refund", Type.REFUND, "PAY_1", "user-1", "order-1", "user cancellation", 1)));

        service.retry("task-refund");

        verify(paymentGateway).refund("PAY_1", Money.of(120000, "VND").amount(), "VND",
                "user cancellation", "order:order-1:refund:PAY_1");
        verify(taskPort).markCompleted("task-refund");
    }

    @Test
    void refundsGroupTaskWithPersistedAmountWithoutRequiringOrderRow() {
        when(taskPort.findById("refund:group:group-1:PAY_1")).thenReturn(Optional.of(new Task(
                "refund:group:group-1:PAY_1", Type.REFUND, "PAY_1", "user-1", "group-1",
                "duplicate payment capture", 0, Money.of(100, "VND").amount(), "VND")));

        service.retry("refund:group:group-1:PAY_1");

        verify(paymentGateway).refund("PAY_1", Money.of(100, "VND").amount(), "VND",
                "duplicate payment capture", "group:group-1:refund:PAY_1");
        verify(taskPort).markCompleted("refund:group:group-1:PAY_1");
        verifyNoInteractions(orderPersistencePort);
    }

    @Test
    void recordsAFailureWithExponentialBackoffAndLeavesTheTaskRetryable() {
        when(taskPort.findById("task-3")).thenReturn(Optional.of(new Task(
                "task-3", Type.RESERVATION_RELEASE, "res-1", "user-1", "order-1", "aborted", 2)));
        doThrow(new IllegalStateException("inventory unavailable"))
                .when(stockGateway).release("res-1", "aborted");

        service.retry("task-3");

        // attempt 3 -> 1 << 3 == 8 seconds of backoff, still short of MAX_ATTEMPTS
        verify(taskPort).markFailed("task-3", "inventory unavailable", NOW.plusSeconds(8), false);
        verify(taskPort, never()).markCompleted(anyString());
    }

    @Test
    void deadLettersTheTaskOnTheFinalAttempt() {
        when(taskPort.findById("task-4")).thenReturn(Optional.of(new Task(
                "task-4", Type.VOUCHER_RELEASE, "voucher-1", "user-1", "order-1", "aborted",
                CompensationRetryServiceTest.MAX_ATTEMPTS - 1)));
        doThrow(new IllegalStateException("promotion unavailable"))
                .when(voucherGateway).release("user-1", "order-1", "aborted");

        service.retry("task-4");

        verify(taskPort).markFailed("task-4", "promotion unavailable", NOW.plusSeconds(1024), true);
    }

    @Test
    void capsTheBackoffDelayForAHighAttemptCount() {
        when(taskPort.findById("task-5")).thenReturn(Optional.of(new Task(
                "task-5", Type.RESERVATION_RELEASE, "res-1", "user-1", "order-1", "aborted", 20)));
        doThrow(new IllegalStateException("still failing"))
                .when(stockGateway).release("res-1", "aborted");

        service.retry("task-5");

        // 1 << min(21, 12) == 4096, clamped to the 3600 second ceiling
        verify(taskPort).markFailed("task-5", "still failing", NOW.plusSeconds(3600), true);
    }
}
