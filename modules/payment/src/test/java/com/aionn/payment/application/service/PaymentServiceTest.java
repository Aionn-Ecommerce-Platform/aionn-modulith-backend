package com.aionn.payment.application.service;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.List;

import com.aionn.payment.application.dto.payment.command.ConfirmPaymentCommand;
import com.aionn.payment.application.dto.payment.command.FailPaymentCommand;
import com.aionn.payment.application.dto.payment.command.InitiatePaymentCommand;
import com.aionn.payment.application.dto.payment.PaymentInitiation;
import com.aionn.payment.application.dto.payment.command.RefundPaymentCommand;
import com.aionn.payment.application.port.out.InvoiceStorage;
import com.aionn.payment.application.port.out.PaymentMethodPersistencePort;
import com.aionn.payment.application.port.out.PaymentPersistencePort;
import com.aionn.payment.application.port.out.PaymentProviderClient;
import com.aionn.payment.application.port.out.PaymentProviderRouter;
import com.aionn.payment.application.port.out.RefundOperationPersistencePort;
import com.aionn.payment.application.port.out.TransactionLedgerPersistencePort;
import com.aionn.payment.application.port.out.integration.PaymentIntegrationEventPublisherPort;
import com.aionn.payment.domain.exception.PaymentErrorCode;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.payment.domain.model.Payment;
import com.aionn.payment.domain.model.PaymentMethod;
import com.aionn.payment.domain.model.RefundOperation;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.payment.domain.valueobject.PaymentStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

        @Mock
        private PaymentPersistencePort paymentPersistencePort;
        @Mock
        private PaymentMethodPersistencePort paymentMethodPersistencePort;
        @Mock
        private TransactionLedgerPersistencePort transactionLedgerPersistencePort;
        @Mock
        private RefundOperationPersistencePort refundOperationPersistencePort;
        @Mock
        private PaymentProviderRouter providerRouter;
        @Mock
        private InvoiceStorage invoiceStorage;
        @Mock
        private EventPublisher eventPublisher;
        @Mock
        private PaymentIntegrationEventPublisherPort integrationEventPublisher;
        @Mock
        private OrderQueryPort orderQueryPort;
        @Mock
        private PaymentProviderClient providerClient;
        @Mock
        private TransactionTemplate transactionTemplate;

        private final Instant fixedInstant = Instant.parse("2026-01-01T00:00:00Z");
        private final Clock clock = FIXED;

        private PaymentService service;

        @BeforeEach
        void setUp() {
                lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation ->
                                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
                lenient().when(refundOperationPersistencePort.findByIdempotencyKey(anyString()))
                                .thenReturn(Optional.empty());
                lenient().when(refundOperationPersistencePort.sumReservedAmount(anyString()))
                                .thenReturn(BigDecimal.ZERO);
                lenient().when(refundOperationPersistencePort.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
                service = new PaymentService(
                                paymentPersistencePort,
                                paymentMethodPersistencePort,
                                transactionLedgerPersistencePort,
                                providerRouter,
                                refundOperationPersistencePort,
                                invoiceStorage,
                                eventPublisher,
                                integrationEventPublisher,
                                orderQueryPort,
                                clock,
                                transactionTemplate);
        }

        private static OrderQueryPort.OrderSummary orderSummary(
                        String orderId, String userId, BigDecimal amount, String currency) {
                return new OrderQueryPort.OrderSummary(orderId, userId, "merchant-1", amount, currency);
        }

        @Test
        void initiateReturnsExistingWhenIdempotencyKeyMatches() {
                Payment existing = Payment.initiate("p1", "o1", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE, "idem-1",
                                fixedInstant);
                when(paymentPersistencePort.findByIdempotencyKey("idem-1")).thenReturn(Optional.of(existing));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o1", "u1", null, PaymentGatewayKind.STRIPE, "idem-1"));

                assertThat(result.payment().getPaymentId()).isEqualTo("p1");
                verify(paymentPersistencePort, never()).save(any());
                verify(providerRouter, never()).route(any());
        }

        @Test
        void initiateReplayForPendingVnpayRegeneratesRedirectUrlWithoutSaving() {
                Payment existing = Payment.initiate("p-vn-1", "o-vn-1", "u-vn-1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY, "idem-vn-1",
                                fixedInstant);
                when(paymentPersistencePort.findByIdempotencyKey("idem-vn-1")).thenReturn(Optional.of(existing));
                when(providerRouter.route(PaymentGatewayKind.VNPAY)).thenReturn(providerClient);
                when(providerClient.authorize(any())).thenReturn(new PaymentProviderClient.Authorization(
                                false, "p-vn-1", "https://sandbox.vnpayment.vn/regenerated", null, null));
                String returnUrl = "https://api.tuantranpro.id.vn/api/v1/payments/vnpay/return";

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o-vn-1", "u-vn-1", null, PaymentGatewayKind.VNPAY, "idem-vn-1",
                                null, null, null, returnUrl));

                assertThat(result.payment().getPaymentId()).isEqualTo("p-vn-1");
                assertThat(result.redirectUrl()).isEqualTo("https://sandbox.vnpayment.vn/regenerated");
                ArgumentCaptor<PaymentProviderClient.AuthorizationRequest> captor = ArgumentCaptor
                                .forClass(PaymentProviderClient.AuthorizationRequest.class);
                verify(providerClient).authorize(captor.capture());
                assertThat(captor.getValue().paymentId()).isEqualTo("p-vn-1");
                assertThat(captor.getValue().orderId()).isEqualTo("o-vn-1");
                assertThat(captor.getValue().amount()).isEqualByComparingTo("100");
                assertThat(captor.getValue().idempotencyKey()).isEqualTo("idem-vn-1");
                assertThat(captor.getValue().returnUrl()).isEqualTo(returnUrl);
                verify(paymentPersistencePort, never()).save(any());
        }

        @Test
        void initiateReplayForPendingStripeRegeneratesThreeDsHandoff() {
                Payment existing = Payment.initiate("p-stripe-1", "o-stripe-1", "u-stripe-1", "m1",
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-stripe-1", fixedInstant);
                existing.recordTransactionNo("pi_stripe_1", fixedInstant);
                when(paymentPersistencePort.findByIdempotencyKey("idem-stripe-1")).thenReturn(Optional.of(existing));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.replayAuthorization("pi_stripe_1")).thenReturn(
                                new PaymentProviderClient.Authorization(
                                                false, "pi_stripe_1", "https://stripe.test/3ds/replay",
                                                null, null, "secret_replay"));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o-stripe-1", "u-stripe-1", "m1", PaymentGatewayKind.STRIPE, "idem-stripe-1"));

                assertThat(result.payment().getPaymentId()).isEqualTo("p-stripe-1");
                assertThat(result.redirectUrl()).isEqualTo("https://stripe.test/3ds/replay");
                assertThat(result.clientSecret()).isEqualTo("secret_replay");
                verify(paymentPersistencePort, never()).save(any());
        }

        @Test
        void initiateAsyncReturnsRedirectUrl() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-2")).thenReturn(Optional.empty());
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.VNPAY)).thenReturn(providerClient);
                when(orderQueryPort.findOrderSummary("o2")).thenReturn(Optional.of(
                                orderSummary("o2", "u2", new BigDecimal("100"), "VND")));
                when(providerClient.authorize(any())).thenReturn(new PaymentProviderClient.Authorization(
                                false, null, "https://vnpay.example/redirect", null, null));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o2", "u2", null, PaymentGatewayKind.VNPAY, "idem-2"));

                assertThat(result.payment().getStatus()).isEqualTo(PaymentStatus.INITIATED);
                assertThat(result.redirectUrl()).isEqualTo("https://vnpay.example/redirect");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void initiateUsesVerifiedSavedMethodGatewayToken() {
                PaymentMethod savedMethod = PaymentMethod.link(
                                "m1", "u1", "VISA", "4242", "pm_saved_1", fixedInstant);
                savedMethod.verify(fixedInstant);
                java.util.concurrent.atomic.AtomicReference<Payment> persisted = new java.util.concurrent.atomic.AtomicReference<>();
                when(paymentPersistencePort.findByIdempotencyKey("idem-saved")).thenReturn(Optional.empty());
                when(orderQueryPort.findOrderSummary("o-saved")).thenReturn(Optional.of(
                                orderSummary("o-saved", "u1", new BigDecimal("100"), "VND")));
                when(paymentMethodPersistencePort.findById("m1")).thenReturn(Optional.of(savedMethod));
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(invocation -> {
                        Payment payment = invocation.getArgument(0);
                        persisted.set(payment);
                        return payment;
                });
                when(paymentPersistencePort.lockById(anyString())).thenAnswer(invocation -> Optional.ofNullable(persisted.get()));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.authorize(any())).thenReturn(new PaymentProviderClient.Authorization(
                                false, "pi_saved", null, null, null));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o-saved", "u1", "m1", PaymentGatewayKind.STRIPE, "idem-saved"));

                assertThat(result.payment().getPaymentMethodId()).isEqualTo("m1");
                assertThat(result.payment().getStatus()).isEqualTo(PaymentStatus.INITIATED);
                ArgumentCaptor<PaymentProviderClient.AuthorizationRequest> request =
                                ArgumentCaptor.forClass(PaymentProviderClient.AuthorizationRequest.class);
                verify(providerClient).authorize(request.capture());
                assertThat(request.getValue().paymentMethodToken()).isEqualTo("pm_saved_1");
        }

        @Test
        void initiateRejectsUnverifiedMethod() {
                PaymentMethod linked = PaymentMethod.link("m1", "u1", "stripe", "4242", "tok", fixedInstant);
                when(paymentPersistencePort.findByIdempotencyKey("idem-3")).thenReturn(Optional.empty());
                when(orderQueryPort.findOrderSummary("o3")).thenReturn(Optional.of(
                                orderSummary("o3", "u1", new BigDecimal("50"), "VND")));
                when(paymentMethodPersistencePort.findById("m1")).thenReturn(Optional.of(linked));

                assertThatThrownBy(() -> service.initiate(new InitiatePaymentCommand(
                                "o3", "u1", "m1", PaymentGatewayKind.STRIPE, "idem-3")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.METHOD_NOT_VERIFIED.getCode());
        }

        @Test
        void confirmMarksPaidAndPublishesIntegrationEvent() {
                Payment payment = Payment.initiate("p4", "o4", "u4", null,
                                Money.of(new BigDecimal("75"), "VND"), PaymentGatewayKind.STRIPE, "idem-4",
                                fixedInstant);
                when(paymentPersistencePort.findById("p4")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p4")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(invoiceStorage.storeInvoiceUrl("p4", "o4")).thenReturn("https://invoice.example/p4.pdf");

                Payment result = service.confirm(new ConfirmPaymentCommand(
                                "p4", "txn-4", new BigDecimal("75"), "VND"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                assertThat(result.getTransactionNo()).isEqualTo("txn-4");
                assertThat(result.getInvoiceUrl()).isEqualTo("https://invoice.example/p4.pdf");
                verify(transactionLedgerPersistencePort).save(any());
                verify(integrationEventPublisher).publishPaymentCaptured(eq("p4"), eq("o4"), eq("txn-4"),
                                any(BigDecimal.class), eq("VND"));
        }

        @Test
        void failMarksFailedAndPublishesEvent() {
                Payment payment = Payment.initiate("p5", "o5", "u5", null,
                                Money.of(new BigDecimal("75"), "VND"), PaymentGatewayKind.STRIPE, "idem-5",
                                fixedInstant);
                when(paymentPersistencePort.lockById("p5")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

                Payment result = service.fail(new FailPaymentCommand("p5", "E1", "boom"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.FAILED);
                verify(integrationEventPublisher).publishPaymentFailed("p5", "o5", "E1", "boom");
        }

        @Test
        void refundCallsProviderAndPersistsLedger() {
                Payment payment = Payment.initiate("p6", "o6", "u6", null,
                                Money.of(new BigDecimal("80"), "VND"), PaymentGatewayKind.STRIPE, "idem-6",
                                fixedInstant);
                payment.markPaid("txn-6", fixedInstant);
                when(paymentPersistencePort.lockById("p6")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.refund(any())).thenReturn(
                                new PaymentProviderClient.Refund(true, "rf-1", null));

                Payment result = service.refund(new RefundPaymentCommand(
                                "p6", new BigDecimal("80"), "VND", "duplicate", "refund-key-1"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
                verify(transactionLedgerPersistencePort).save(any());
                verify(integrationEventPublisher).publishPaymentRefunded(eq("p6"), eq("o6"),
                                eq("rf-1"), any(BigDecimal.class), eq("VND"), eq("duplicate"));
                ArgumentCaptor<PaymentProviderClient.RefundRequest> requestCaptor =
                                ArgumentCaptor.forClass(PaymentProviderClient.RefundRequest.class);
                verify(providerClient).refund(requestCaptor.capture());
                assertThat(requestCaptor.getValue().idempotencyKey()).isEqualTo("refund-key-1");
        }

        @Test
        void refundDeclinedFromProviderThrows() {
                Payment payment = Payment.initiate("p7", "o7", "u7", null,
                                Money.of(new BigDecimal("50"), "VND"), PaymentGatewayKind.STRIPE, "idem-7",
                                fixedInstant);
                payment.markPaid("txn-7", fixedInstant);
                when(paymentPersistencePort.lockById("p7")).thenReturn(Optional.of(payment));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.refund(any())).thenReturn(
                                new PaymentProviderClient.Refund(false, null, "no-funds"));

                assertThatThrownBy(() -> service.refund(new RefundPaymentCommand(
                                "p7", new BigDecimal("10"), "VND", "x", "refund-key-2")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_GATEWAY_ERROR.getCode());
        }

        @Test
        void refundRejectsExcessBeforeCallingProvider() {
                Payment payment = Payment.initiate("p-limit", "o-limit", "u1", null,
                                Money.of(new BigDecimal("50"), "VND"), PaymentGatewayKind.STRIPE, "idem-limit",
                                fixedInstant);
                payment.markPaid("txn-limit", fixedInstant);
                when(paymentPersistencePort.lockById("p-limit")).thenReturn(Optional.of(payment));

                assertThatThrownBy(() -> service.refund(new RefundPaymentCommand(
                                "p-limit", new BigDecimal("51"), "VND", "too much", "refund-limit")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_AMOUNT_EXCEEDED.getCode());

                verify(providerRouter, never()).route(any());
                verify(refundOperationPersistencePort, never()).save(any());
        }

        @Test
        void adminRefundRejectsWhenOrderIsNeitherCancelledNorReturned() {
                Payment payment = Payment.initiate("p-admin", "o-admin", "u1", null,
                                Money.of(new BigDecimal("80"), "VND"), PaymentGatewayKind.STRIPE, "idem-admin",
                                fixedInstant);
                payment.markPaid("txn-admin", fixedInstant);
                when(paymentPersistencePort.lockById("p-admin")).thenReturn(Optional.of(payment));
                when(orderQueryPort.findOrderSummary("o-admin")).thenReturn(Optional.of(
                                new OrderQueryPort.OrderSummary(
                                                "o-admin", "u1", "m1", new BigDecimal("80"), "VND",
                                                "APPROVED", null)));
                when(orderQueryPort.hasApprovedReturnForOrder("o-admin")).thenReturn(false);

                assertThatThrownBy(() -> service.refund(new RefundPaymentCommand(
                                "p-admin", new BigDecimal("80"), "VND", "manual", "refund-admin", true)))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_REFUND_NOT_ALLOWED.getCode());

                verify(providerRouter, never()).route(any());
        }

        @Test
        void adminRefundAllowsCancelledOrder() {
                Payment payment = Payment.initiate("p-admin-cancel", "o-admin-cancel", "u1", null,
                                Money.of(new BigDecimal("80"), "VND"), PaymentGatewayKind.STRIPE, "idem-admin-cancel",
                                fixedInstant);
                payment.markPaid("txn-admin-cancel", fixedInstant);
                when(paymentPersistencePort.lockById("p-admin-cancel")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(orderQueryPort.findOrderSummary("o-admin-cancel")).thenReturn(Optional.of(
                                new OrderQueryPort.OrderSummary(
                                                "o-admin-cancel", "u1", "m1", new BigDecimal("80"), "VND",
                                                "CANCELLED", null)));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.refund(any())).thenReturn(
                                new PaymentProviderClient.Refund(true, "rf-admin", null));

                Payment result = service.refund(new RefundPaymentCommand(
                                "p-admin-cancel", new BigDecimal("80"), "VND", "cancelled", "refund-admin-cancel",
                                true));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        }

        @Test
        void refundIncludesPendingOperationsInCumulativeGuard() {
                Payment payment = Payment.initiate("p-pending", "o-pending", "u1", null,
                                Money.of(new BigDecimal("50"), "VND"), PaymentGatewayKind.STRIPE, "idem-pending",
                                fixedInstant);
                payment.markPaid("txn-pending", fixedInstant);
                when(paymentPersistencePort.lockById("p-pending")).thenReturn(Optional.of(payment));
                when(refundOperationPersistencePort.sumReservedAmount("p-pending")).thenReturn(new BigDecimal("40"));

                assertThatThrownBy(() -> service.refund(new RefundPaymentCommand(
                                "p-pending", new BigDecimal("20"), "VND", "second", "refund-second")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_AMOUNT_EXCEEDED.getCode());

                verify(providerRouter, never()).route(any());
        }

        @Test
        void refundReplayReturnsCompletedPaymentWithoutCallingProvider() {
                Payment payment = Payment.initiate("p-replay", "o-replay", "u1", null,
                                Money.of(new BigDecimal("50"), "VND"), PaymentGatewayKind.STRIPE, "idem-replay",
                                fixedInstant);
                payment.markPaid("txn-replay", fixedInstant);
                payment.refund("provider-refund", Money.of(new BigDecimal("50"), "VND"), "duplicate", fixedInstant);
                RefundOperation completed = new RefundOperation("refund-replay", "p-replay",
                                new BigDecimal("50"), "VND", "duplicate", RefundOperation.Status.SUCCEEDED,
                                "provider-refund", null, fixedInstant, fixedInstant);
                when(paymentPersistencePort.lockById("p-replay")).thenReturn(Optional.of(payment));
                when(refundOperationPersistencePort.findByIdempotencyKey("refund-replay"))
                                .thenReturn(Optional.of(completed));

                Payment result = service.refund(new RefundPaymentCommand(
                                "p-replay", new BigDecimal("50"), "VND", "duplicate", "refund-replay"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
                verify(providerRouter, never()).route(any());
        }

        @Test
        void refundRejectsReusedKeyWithDifferentPayload() {
                Payment payment = Payment.initiate("p-conflict", "o-conflict", "u1", null,
                                Money.of(new BigDecimal("50"), "VND"), PaymentGatewayKind.STRIPE, "idem-conflict",
                                fixedInstant);
                payment.markPaid("txn-conflict", fixedInstant);
                RefundOperation pending = new RefundOperation("refund-conflict", "p-conflict",
                                new BigDecimal("10"), "VND", "first", RefundOperation.Status.PENDING,
                                null, null, fixedInstant, fixedInstant);
                when(paymentPersistencePort.lockById("p-conflict")).thenReturn(Optional.of(payment));
                when(refundOperationPersistencePort.findByIdempotencyKey("refund-conflict"))
                                .thenReturn(Optional.of(pending));

                assertThatThrownBy(() -> service.refund(new RefundPaymentCommand(
                                "p-conflict", new BigDecimal("11"), "VND", "second", "refund-conflict")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.REFUND_IDEMPOTENCY_CONFLICT.getCode());

                verify(providerRouter, never()).route(any());
        }

        @Test
        void getForUserOtherUserThrowsNotFound() {
                Payment payment = Payment.initiate("p8", "o8", "u8", null,
                                Money.of(new BigDecimal("50"), "VND"), PaymentGatewayKind.STRIPE, "idem-8",
                                fixedInstant);
                when(paymentPersistencePort.findById("p8")).thenReturn(Optional.of(payment));

                assertThatThrownBy(() -> service.getForUser("p8", "OTHER"))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_NOT_FOUND.getCode());
        }

        @Test
        void requiredMissingThrowsNotFound() {
                when(paymentPersistencePort.findById(anyString())).thenReturn(Optional.empty());

                assertThatThrownBy(() -> service.get("missing"))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_NOT_FOUND.getCode());
        }

        @Test
        void initiateCapturedDirectly() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-captured")).thenReturn(Optional.empty());
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(orderQueryPort.findOrderSummary("o-cap")).thenReturn(Optional
                                .of(new OrderQueryPort.OrderSummary(
                                                "o-cap", "u1", "m-cap", new BigDecimal("100"), "VND")));
                when(providerClient.authorize(any())).thenReturn(new PaymentProviderClient.Authorization(
                                true, "txn-cap", null, null, null));
                Payment capturedPayment = Payment.initiate("p-cap", "o-cap", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"),
                                PaymentGatewayKind.STRIPE, "idem-captured", fixedInstant);
                when(paymentPersistencePort.findById(any())).thenReturn(Optional.of(capturedPayment));
                when(paymentPersistencePort.lockById(any())).thenReturn(Optional.of(capturedPayment));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o-cap", "u1", null, PaymentGatewayKind.STRIPE, "idem-captured"));

                assertThat(result.payment().getStatus()).isEqualTo(PaymentStatus.PAID);
        }

        @Test
        void initiateDeclineCodeDirectly() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-decline")).thenReturn(Optional.empty());
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(orderQueryPort.findOrderSummary("o-dec")).thenReturn(Optional.of(
                                orderSummary("o-dec", "u1", new BigDecimal("100"), "VND")));
                when(providerClient.authorize(any())).thenReturn(new PaymentProviderClient.Authorization(
                                false, null, null, "CARD_DECLINED", "insufficient funds"));
                when(paymentPersistencePort.lockById(any())).thenReturn(Optional.of(
                                Payment.initiate("p-dec", "o-dec", "u1", null, Money.of(new BigDecimal("100"), "VND"),
                                                PaymentGatewayKind.STRIPE, "idem-decline", fixedInstant)));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o-dec", "u1", null, PaymentGatewayKind.STRIPE, "idem-decline"));

                assertThat(result.payment().getStatus()).isEqualTo(PaymentStatus.FAILED);
        }

        @Test
        void confirmIdempotencyAlreadyPaid() {
                Payment payment = Payment.initiate("p-paid", "o-paid", "u-paid", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE, "idem-paid",
                                fixedInstant);
                payment.markPaid("txn-paid", fixedInstant);
                when(paymentPersistencePort.findById("p-paid")).thenReturn(Optional.of(payment));

                Payment result = service.confirm(new ConfirmPaymentCommand(
                                "p-paid", "txn-paid", new BigDecimal("100"), "VND"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                verify(paymentPersistencePort, never()).save(any());
        }

        @Test
        void confirmHandlesInvoiceAttachmentFailureGracefully() {
                Payment payment = Payment.initiate("p-fail-inv", "o-fail-inv", "u-fail-inv", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE, "idem-fail-inv",
                                fixedInstant);
                when(paymentPersistencePort.findById("p-fail-inv")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-fail-inv")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(invoiceStorage.storeInvoiceUrl(any(), any()))
                                .thenThrow(new RuntimeException("Storage unavailable"));

                Payment result = service.confirm(new ConfirmPaymentCommand(
                                "p-fail-inv", "txn-123", new BigDecimal("100"), "VND"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                assertThat(result.getInvoiceUrl()).isNull();
                verify(integrationEventPublisher).publishPaymentCaptured(any(), any(), any(), any(), any());
        }

        @Test
        void failIdempotencyAlreadyFailed() {
                Payment payment = Payment.initiate("p-f", "o-f", "u-f", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE, "idem-f",
                                fixedInstant);
                payment.markFailed("E1", "reason", fixedInstant);
                when(paymentPersistencePort.lockById("p-f")).thenReturn(Optional.of(payment));

                Payment result = service.fail(new FailPaymentCommand("p-f", "E1", "reason"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.FAILED);
                verify(paymentPersistencePort, never()).save(any());
        }

        @Test
        void listByOrderIdReturnsPayments() {
                Payment payment = Payment.initiate("p-list", "o-list", "u-list", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE, "idem-list",
                                fixedInstant);
                when(paymentPersistencePort.findByOrderId("o-list")).thenReturn(List.of(payment));

                List<Payment> results = service.listByOrderId("o-list");

                assertThat(results).hasSize(1);
                assertThat(results.get(0).getPaymentId()).isEqualTo("p-list");
        }

        @Test
        void initiateUsesAuthoritativeOrderAmountAndCurrency() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-authoritative")).thenReturn(Optional.empty());
                when(orderQueryPort.findOrderSummary("o-authoritative")).thenReturn(Optional.of(
                                orderSummary("o-authoritative", "u1", new BigDecimal("250000"), "VND")));
                when(paymentPersistencePort.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.VNPAY)).thenReturn(providerClient);
                when(providerClient.authorize(any())).thenReturn(new PaymentProviderClient.Authorization(
                                false, null, "https://pay.example", null, null));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o-authoritative", "u1", null,
                                PaymentGatewayKind.VNPAY, "idem-authoritative"));

                assertThat(result.payment().getAmount().amount()).isEqualByComparingTo("250000");
                assertThat(result.payment().getAmount().currency()).isEqualTo("VND");
                ArgumentCaptor<PaymentProviderClient.AuthorizationRequest> request =
                                ArgumentCaptor.forClass(PaymentProviderClient.AuthorizationRequest.class);
                verify(providerClient).authorize(request.capture());
                assertThat(request.getValue().amount()).isEqualByComparingTo("250000");
                assertThat(request.getValue().currency()).isEqualTo("VND");
                assertThat(request.getValue().merchantId()).isEqualTo("merchant-1");
        }

        @Test
        void initiateRejectsOrderOwnedByAnotherUser() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-foreign")).thenReturn(Optional.empty());
                when(orderQueryPort.findOrderSummary("o-foreign")).thenReturn(Optional.of(
                                orderSummary("o-foreign", "other-user", new BigDecimal("100"), "VND")));

                assertThatThrownBy(() -> service.initiate(new InitiatePaymentCommand(
                                "o-foreign", "u1", null, PaymentGatewayKind.STRIPE, "idem-foreign")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_NOT_FOUND.getCode());

                verify(paymentPersistencePort, never()).save(any());
                verify(providerRouter, never()).route(any());
        }

        @Test
        void confirmRejectsGatewayAmountMismatch() {
                Payment payment = Payment.initiate("p-mismatch", "o1", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY,
                                "idem-mismatch", fixedInstant);
                when(paymentPersistencePort.findById("p-mismatch")).thenReturn(Optional.of(payment));

                assertThatThrownBy(() -> service.confirm(new ConfirmPaymentCommand(
                                "p-mismatch", "txn-1", new BigDecimal("1"), "VND")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.INVALID_ARGUMENT.getCode());

                assertThat(payment.getStatus()).isEqualTo(PaymentStatus.INITIATED);
                verify(paymentPersistencePort, never()).save(any());
                verify(transactionLedgerPersistencePort, never()).save(any());
        }

        @Test
        void confirmDoesNotWriteLedgerWhenConcurrentWebhookAlreadyPaid() {
                Payment pending = Payment.initiate("p-race", "o-race", "u-race", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-race-confirm", fixedInstant);
                Payment paidByOtherWebhook = Payment.initiate("p-race", "o-race", "u-race", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-race-confirm", fixedInstant);
                paidByOtherWebhook.markPaid("txn-race", fixedInstant);
                when(paymentPersistencePort.findById("p-race")).thenReturn(Optional.of(pending));
                when(paymentPersistencePort.lockById("p-race")).thenReturn(Optional.of(paidByOtherWebhook));

                Payment result = service.confirm(new ConfirmPaymentCommand(
                                "p-race", "txn-race", new BigDecimal("100"), "VND"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                verify(paymentPersistencePort, never()).save(any());
                verify(transactionLedgerPersistencePort, never()).save(any());
                verify(invoiceStorage, never()).storeInvoiceUrl(any(), any());
                verify(integrationEventPublisher, never()).publishPaymentCaptured(
                                any(), any(), any(), any(), any());
        }

        @Test
        void failDoesNotOverwritePaymentAlreadyCapturedByAnotherWebhook() {
                Payment paidByOtherWebhook = Payment.initiate("p-race-fail", "o-race-fail", "u-race", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-race-fail", fixedInstant);
                paidByOtherWebhook.markPaid("txn-race", fixedInstant);
                when(paymentPersistencePort.lockById("p-race-fail")).thenReturn(Optional.of(paidByOtherWebhook));

                Payment result = service.fail(new FailPaymentCommand("p-race-fail", "E1", "late failure"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                verify(paymentPersistencePort, never()).save(any());
                verify(integrationEventPublisher, never()).publishPaymentFailed(
                                any(), any(), any(), any());
        }

        @Test
        void initiateReturnsWinningPaymentWhenConcurrentInsertHitsUniqueKey() {
                Payment winner = Payment.initiate("p-win", "o-win", "u-win", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-race-init", fixedInstant);
                AtomicBoolean firstLookup = new AtomicBoolean(true);
                when(paymentPersistencePort.findByIdempotencyKey("idem-race-init"))
                                .thenAnswer(invocation -> firstLookup.getAndSet(false)
                                                ? Optional.empty()
                                                : Optional.of(winner));
                when(orderQueryPort.findOrderSummary("o-win")).thenReturn(Optional.of(
                                orderSummary("o-win", "u-win", new BigDecimal("100"), "VND")));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenThrow(new DataIntegrityViolationException("duplicate idempotency key"));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "o-win", "u-win", null, PaymentGatewayKind.STRIPE, "idem-race-init"));

                assertThat(result.payment().getPaymentId()).isEqualTo("p-win");
                verify(providerRouter, never()).route(any());
        }

        @Test
        void initiateGroupPaymentSumsOrderTotalsAndUsesGroupId() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-group"))
                                .thenReturn(Optional.empty());
                when(orderQueryPort.findOrderSummary("o1")).thenReturn(Optional.of(
                                orderSummary("o1", "u1", new BigDecimal("100"), "VND")));
                when(orderQueryPort.findOrderSummary("o2")).thenReturn(Optional.of(
                                orderSummary("o2", "u1", new BigDecimal("200"), "VND")));
                when(paymentPersistencePort.findByOrderId("group-1")).thenReturn(List.of());
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.authorize(any())).thenReturn(
                                new PaymentProviderClient.Authorization(
                                                false, null, "https://stripe.example/pay", null, null));

                PaymentInitiation result = service.initiate(new InitiatePaymentCommand(
                                "group-1", "u1", null, PaymentGatewayKind.STRIPE, "idem-group",
                                List.of("o1", "o2"), "group-1"));

                assertThat(result.payment().getOrderId()).isEqualTo("group-1");
                assertThat(result.payment().getAmount().amount())
                                .isEqualByComparingTo(new BigDecimal("300"));
                assertThat(result.payment().getAmount().currency()).isEqualTo("VND");

                ArgumentCaptor<PaymentProviderClient.AuthorizationRequest> captor =
                                ArgumentCaptor.forClass(PaymentProviderClient.AuthorizationRequest.class);
                verify(providerClient).authorize(captor.capture());
                assertThat(captor.getValue().orderId()).isEqualTo("group-1");
                assertThat(captor.getValue().amount()).isEqualByComparingTo(new BigDecimal("300"));
                assertThat(captor.getValue().merchantId()).isEqualTo("merchant-1");
        }

        @Test
        void initiateGroupPaymentRejectsMixedCurrencies() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-group-mixed"))
                                .thenReturn(Optional.empty());
                when(orderQueryPort.findOrderSummary("o1")).thenReturn(Optional.of(
                                orderSummary("o1", "u1", new BigDecimal("100"), "VND")));
                when(orderQueryPort.findOrderSummary("o2")).thenReturn(Optional.of(
                                orderSummary("o2", "u1", new BigDecimal("200"), "USD")));

                assertThatThrownBy(() -> service.initiate(new InitiatePaymentCommand(
                                "group-1", "u1", null, PaymentGatewayKind.STRIPE,
                                "idem-group-mixed", List.of("o1", "o2"), "group-1")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.INVALID_ARGUMENT.getCode());
                verify(paymentPersistencePort, never()).save(any());
        }

        @Test
        void initiateGroupPaymentRejectsOrderOwnedByAnotherUser() {
                when(paymentPersistencePort.findByIdempotencyKey("idem-group-foreign"))
                                .thenReturn(Optional.empty());
                when(orderQueryPort.findOrderSummary("o1")).thenReturn(Optional.of(
                                orderSummary("o1", "someone-else", new BigDecimal("100"), "VND")));

                assertThatThrownBy(() -> service.initiate(new InitiatePaymentCommand(
                                "group-1", "u1", null, PaymentGatewayKind.STRIPE,
                                "idem-group-foreign", List.of("o1", "o2"), "group-1")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_NOT_FOUND.getCode());
        }

        @Test
        void initiateRejectsConcurrentWinnerWithDifferentOrder() {
                Payment otherOrder = Payment.initiate("p-other", "o-other", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-race-foreign", fixedInstant);
                AtomicBoolean firstLookup = new AtomicBoolean(true);
                when(paymentPersistencePort.findByIdempotencyKey("idem-race-foreign"))
                                .thenAnswer(invocation -> firstLookup.getAndSet(false)
                                                ? Optional.empty()
                                                : Optional.of(otherOrder));
                when(orderQueryPort.findOrderSummary("o-race-foreign")).thenReturn(Optional.of(
                                orderSummary("o-race-foreign", "u1", new BigDecimal("100"), "VND")));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenThrow(new DataIntegrityViolationException("duplicate idempotency key"));

                assertThatThrownBy(() -> service.initiate(new InitiatePaymentCommand(
                                "o-race-foreign", "u1", null, PaymentGatewayKind.STRIPE,
                                "idem-race-foreign")))
                                .isInstanceOf(PaymentException.class)
                                .extracting("errorCode")
                                .isEqualTo(PaymentErrorCode.PAYMENT_DUPLICATE.getCode());
        }

        @Test
        void syncMarksPaymentPaidWhenProviderReportsSucceeded() {
                Payment payment = Payment.initiate("p-sync", "o-sync", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-sync", fixedInstant);
                payment.recordTransactionNo("pi_sync", fixedInstant);
                when(paymentPersistencePort.findById("p-sync")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-sync")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.fetchStatus("pi_sync"))
                                .thenReturn(new PaymentProviderClient.ProviderStatus(
                                                "succeeded", new BigDecimal("100"), "VND",
                                                "pi_sync", null, null));

                Payment result = service.sync("p-sync", "u1");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                assertThat(result.getTransactionNo()).isEqualTo("pi_sync");
                verify(transactionLedgerPersistencePort).save(any());
        }

        @Test
        void cancelFailsPaymentThatStillAwaitsAuthentication() {
                Payment payment = Payment.initiate("p-cancel", "o-cancel", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-cancel", fixedInstant);
                payment.recordTransactionNo("pi_cancel", fixedInstant);
                when(paymentPersistencePort.findById("p-cancel")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-cancel")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.fetchStatus("pi_cancel"))
                                .thenReturn(new PaymentProviderClient.ProviderStatus(
                                                "requires_action", new BigDecimal("100"), "VND",
                                                "pi_cancel", null, null));
                when(providerClient.cancel("pi_cancel")).thenReturn(true);

                Payment result = service.cancel("p-cancel", "u1", "closed 3ds modal");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.FAILED);
                assertThat(result.getErrorCode()).isEqualTo("PAYMENT_ABANDONED");
                verify(integrationEventPublisher).publishPaymentFailed(
                                "p-cancel", "o-cancel", "PAYMENT_ABANDONED", "closed 3ds modal");
        }

        @Test
        void cancelLeavesPaymentPendingWhenProviderCannotStopTheCapture() {
                Payment payment = Payment.initiate("p-cancel-2", "o-cancel-2", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-cancel-2", fixedInstant);
                payment.recordTransactionNo("pi_cancel_2", fixedInstant);
                when(paymentPersistencePort.findById("p-cancel-2")).thenReturn(Optional.of(payment));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.fetchStatus("pi_cancel_2"))
                                .thenReturn(new PaymentProviderClient.ProviderStatus(
                                                "requires_action", new BigDecimal("100"), "VND",
                                                "pi_cancel_2", null, null));
                when(providerClient.cancel("pi_cancel_2")).thenReturn(false);

                Payment result = service.cancel("p-cancel-2", "u1", "closed 3ds modal");

                assertThat(result.getStatus()).isNotEqualTo(PaymentStatus.FAILED);
                verify(integrationEventPublisher, never()).publishPaymentFailed(
                                any(), any(), any(), any());
        }

        @Test
        void cancelPendingForOrderCancelsPendingPayment() {
                Payment payment = Payment.initiate("p-order-cancel", "o-order-cancel", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-order-cancel", fixedInstant);
                payment.recordTransactionNo("pi_order_cancel", fixedInstant);
                when(paymentPersistencePort.findByOrderId("o-order-cancel")).thenReturn(List.of(payment));
                when(paymentPersistencePort.findById("p-order-cancel")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-order-cancel")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.fetchStatus("pi_order_cancel"))
                                .thenReturn(new PaymentProviderClient.ProviderStatus(
                                                "requires_action", new BigDecimal("100"), "VND",
                                                "pi_order_cancel", null, null));
                when(providerClient.cancel("pi_order_cancel")).thenReturn(true);

                int cancelled = service.cancelPendingForOrder("o-order-cancel", "PAYMENT_TIMEOUT",
                                "Payment timeout");

                assertThat(cancelled).isEqualTo(1);
                assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
                assertThat(payment.getErrorCode()).isEqualTo("PAYMENT_TIMEOUT");
                verify(integrationEventPublisher).publishPaymentFailed(
                                "p-order-cancel", "o-order-cancel", "PAYMENT_TIMEOUT", "Payment timeout");
        }

        @Test
        void cancelPendingForOrderRetriesWhileStripeInitiationIsStillInFlight() {
                Payment payment = Payment.initiate("p-in-flight", "o-in-flight", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-in-flight", fixedInstant);
                when(paymentPersistencePort.findByOrderId("o-in-flight")).thenReturn(List.of(payment));
                when(paymentPersistencePort.findById("p-in-flight")).thenReturn(Optional.of(payment));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.supportsCancellation()).thenReturn(true);

                assertThatThrownBy(() -> service.cancelPendingForOrder(
                                "o-in-flight", "ORDER_CANCELLED", "Changed mind"))
                                .isInstanceOf(PaymentException.class)
                                .hasMessageContaining("still in flight");

                assertThat(payment.getStatus()).isEqualTo(PaymentStatus.INITIATED);
                verify(providerClient, never()).cancel(any());
                verify(integrationEventPublisher, never()).publishPaymentFailed(
                                any(), any(), any(), any());
        }

        @Test
        void cancelPendingForOrderSkipsPaidPayment() {
                Payment payment = Payment.initiate("p-paid", "o-paid", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-paid", fixedInstant);
                payment.markPaid("pi_paid", fixedInstant);
                when(paymentPersistencePort.findByOrderId("o-paid")).thenReturn(List.of(payment));

                int cancelled = service.cancelPendingForOrder("o-paid", "USER_CANCELLED", "Changed mind");

                assertThat(cancelled).isZero();
                verify(providerRouter, never()).route(any());
        }

        @Test
        void expirePendingPaymentFailsWithoutProviderTransaction() {
                Payment payment = Payment.initiate("p-timeout", "o-timeout", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY,
                                "idem-timeout", fixedInstant);
                when(paymentPersistencePort.findById("p-timeout")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-timeout")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));

                Payment result = service.expirePendingPayment("p-timeout");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.FAILED);
                assertThat(result.getErrorCode()).isEqualTo("PAYMENT_TIMEOUT");
                verify(providerRouter, never()).route(any());
                verify(integrationEventPublisher).publishPaymentFailed(
                                eq("p-timeout"), eq("o-timeout"), eq("PAYMENT_TIMEOUT"), anyString());
        }

        @Test
        void expirePendingPaymentCancelsProviderIntentWhenStillPending() {
                Payment payment = Payment.initiate("p-timeout", "o-timeout", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-timeout", fixedInstant);
                payment.recordTransactionNo("pi_timeout", fixedInstant);
                when(paymentPersistencePort.findById("p-timeout")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-timeout")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.supportsCancellation()).thenReturn(true);
                when(providerClient.fetchStatus("pi_timeout"))
                                .thenReturn(new PaymentProviderClient.ProviderStatus(
                                                "requires_action", new BigDecimal("100"), "VND",
                                                "pi_timeout", null, null));
                when(providerClient.cancel("pi_timeout")).thenReturn(true);

                Payment result = service.expirePendingPayment("p-timeout");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.FAILED);
                assertThat(result.getErrorCode()).isEqualTo("PAYMENT_TIMEOUT");
                verify(integrationEventPublisher).publishPaymentFailed(
                                eq("p-timeout"), eq("o-timeout"), eq("PAYMENT_TIMEOUT"), anyString());
        }

        @Test
        void expirePendingPaymentConfirmsWhenProviderAlreadySucceeded() {
                Payment payment = Payment.initiate("p-late", "o-late", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.STRIPE,
                                "idem-late", fixedInstant);
                payment.recordTransactionNo("pi_late", fixedInstant);
                when(paymentPersistencePort.findById("p-late")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-late")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(invoiceStorage.storeInvoiceUrl("p-late", "o-late"))
                                .thenReturn("https://invoice.example/late.pdf");
                when(providerRouter.route(PaymentGatewayKind.STRIPE)).thenReturn(providerClient);
                when(providerClient.supportsCancellation()).thenReturn(true);
                when(providerClient.fetchStatus("pi_late"))
                                .thenReturn(new PaymentProviderClient.ProviderStatus(
                                                "succeeded", new BigDecimal("100"), "VND",
                                                "pi_late", null, null));

                Payment result = service.expirePendingPayment("p-late");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                verify(providerClient, never()).cancel(anyString());
                verify(integrationEventPublisher).publishPaymentCaptured(
                                eq("p-late"), eq("o-late"), eq("pi_late"),
                                eq(new BigDecimal("100")), eq("VND"));
        }

        @Test
        void expirePendingPaymentLeavesPendingWhenProviderDoesNotSupportTimeout() {
                Payment payment = Payment.initiate("p-timeout-2", "o-timeout-2", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY,
                                "idem-timeout-2", fixedInstant);
                payment.recordTransactionNo("vnp_timeout", fixedInstant);
                when(paymentPersistencePort.findById("p-timeout-2")).thenReturn(Optional.of(payment));
                when(providerRouter.route(PaymentGatewayKind.VNPAY)).thenReturn(providerClient);
                when(providerClient.supportsCancellation()).thenReturn(false);
                when(providerClient.localExpiryWindow()).thenReturn(null);

                Payment result = service.expirePendingPayment("p-timeout-2");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.INITIATED);
                verify(integrationEventPublisher, never()).publishPaymentFailed(
                                any(), any(), any(), any());
        }

        @Test
        void expirePendingPaymentKeepsVnpayPendingBeforeLocalExpiry() {
                Payment payment = Payment.initiate("p-vnpay-wait", "o-vnpay-wait", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY,
                                "idem-vnpay-wait", fixedInstant.minus(java.time.Duration.ofMinutes(10)));
                payment.recordTransactionNo("vnp_wait", fixedInstant.minus(java.time.Duration.ofMinutes(10)));
                when(paymentPersistencePort.findById("p-vnpay-wait")).thenReturn(Optional.of(payment));
                when(providerRouter.route(PaymentGatewayKind.VNPAY)).thenReturn(providerClient);
                when(providerClient.localExpiryWindow()).thenReturn(java.time.Duration.ofMinutes(20));

                Payment result = service.expirePendingPayment("p-vnpay-wait");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.INITIATED);
                verify(integrationEventPublisher, never()).publishPaymentFailed(
                                any(), any(), any(), any());
        }

        @Test
        void lateVnpayCaptureAfterTimeoutRecoversPaymentAndPublishesCaptured() {
                Payment payment = Payment.initiate("p-vnpay-late", "o-vnpay-late", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY,
                                "idem-vnpay-late", fixedInstant);
                payment.recordTransactionNo("vnp_late", fixedInstant);
                payment.markFailed("PAYMENT_TIMEOUT", "Timed out", fixedInstant);
                when(paymentPersistencePort.findById("p-vnpay-late")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-vnpay-late")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(invoiceStorage.storeInvoiceUrl("p-vnpay-late", "o-vnpay-late"))
                                .thenReturn("https://invoice.example/vnpay-late.pdf");

                Payment result = service.confirm(new ConfirmPaymentCommand(
                                "p-vnpay-late", "vnp_late_txn", new BigDecimal("100"), "VND"));

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.PAID);
                assertThat(result.getErrorCode()).isNull();
                verify(transactionLedgerPersistencePort).save(any());
                verify(integrationEventPublisher).publishPaymentCaptured(
                                eq("p-vnpay-late"), eq("o-vnpay-late"), eq("vnp_late_txn"),
                                eq(new BigDecimal("100")), eq("VND"));
        }

        @Test
        void expirePendingPaymentFailsVnpayAfterLocalExpiry() {
                Payment payment = Payment.initiate("p-vnpay-expired", "o-vnpay-expired", "u1", null,
                                Money.of(new BigDecimal("100"), "VND"), PaymentGatewayKind.VNPAY,
                                "idem-vnpay-expired", fixedInstant.minus(java.time.Duration.ofMinutes(21)));
                payment.recordTransactionNo("vnp_expired", fixedInstant.minus(java.time.Duration.ofMinutes(21)));
                when(paymentPersistencePort.findById("p-vnpay-expired")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.lockById("p-vnpay-expired")).thenReturn(Optional.of(payment));
                when(paymentPersistencePort.save(any(Payment.class)))
                                .thenAnswer(invocation -> invocation.getArgument(0));
                when(providerRouter.route(PaymentGatewayKind.VNPAY)).thenReturn(providerClient);
                when(providerClient.localExpiryWindow()).thenReturn(java.time.Duration.ofMinutes(20));

                Payment result = service.expirePendingPayment("p-vnpay-expired");

                assertThat(result.getStatus()).isEqualTo(PaymentStatus.FAILED);
                assertThat(result.getErrorCode()).isEqualTo("PAYMENT_TIMEOUT");
                verify(integrationEventPublisher).publishPaymentFailed(
                                eq("p-vnpay-expired"), eq("o-vnpay-expired"),
                                eq("PAYMENT_TIMEOUT"), anyString());
        }
}
