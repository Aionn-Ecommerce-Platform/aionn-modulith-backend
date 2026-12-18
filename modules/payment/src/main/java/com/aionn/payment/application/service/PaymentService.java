package com.aionn.payment.application.service;

import com.aionn.contracts.port.ordering.OrderQueryPort;

import com.aionn.payment.application.dto.payment.PaymentInitiation;
import com.aionn.payment.application.dto.payment.command.ConfirmPaymentCommand;
import com.aionn.payment.application.dto.payment.command.FailPaymentCommand;
import com.aionn.payment.application.dto.payment.command.InitiatePaymentCommand;
import com.aionn.payment.application.dto.payment.command.RefundPaymentCommand;
import com.aionn.payment.application.port.out.InvoiceStorage;
import com.aionn.payment.application.port.out.PaymentMethodPersistencePort;
import com.aionn.payment.application.port.out.PaymentProviderClient;
import com.aionn.payment.application.port.out.PaymentProviderRouter;
import com.aionn.payment.application.port.out.PaymentPersistencePort;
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
import com.aionn.payment.domain.model.TransactionLedger;
import com.aionn.payment.domain.valueobject.LedgerEntryType;
import com.aionn.payment.domain.valueobject.PaymentMethodStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Supplier;

@Slf4j
@Service
public class PaymentService {

    private final PaymentPersistencePort paymentPersistencePort;
    private final PaymentMethodPersistencePort paymentMethodPersistencePort;
    private final TransactionLedgerPersistencePort transactionLedgerPersistencePort;
    private final RefundOperationPersistencePort refundOperationPersistencePort;
    private final PaymentProviderRouter providerRouter;
    private final InvoiceStorage invoiceStorage;
    private final EventPublisher eventPublisher;
    private final PaymentIntegrationEventPublisherPort integrationEventPublisher;
    private final OrderQueryPort orderQueryPort;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public PaymentService(PaymentPersistencePort paymentPersistencePort,
            PaymentMethodPersistencePort paymentMethodPersistencePort,
            TransactionLedgerPersistencePort transactionLedgerPersistencePort, PaymentProviderRouter providerRouter,
            RefundOperationPersistencePort refundOperationPersistencePort,
            InvoiceStorage invoiceStorage, EventPublisher eventPublisher,
            PaymentIntegrationEventPublisherPort integrationEventPublisher,
            OrderQueryPort orderQueryPort, Clock clock,
            TransactionTemplate transactionTemplate) {
        this.paymentPersistencePort = paymentPersistencePort;
        this.paymentMethodPersistencePort = paymentMethodPersistencePort;
        this.transactionLedgerPersistencePort = transactionLedgerPersistencePort;
        this.refundOperationPersistencePort = refundOperationPersistencePort;
        this.providerRouter = providerRouter;
        this.invoiceStorage = invoiceStorage;
        this.eventPublisher = eventPublisher;
        this.integrationEventPublisher = integrationEventPublisher;
        this.orderQueryPort = orderQueryPort;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PaymentInitiation initiate(InitiatePaymentCommand command) {
        var existing = inTransaction(() -> paymentPersistencePort.findByIdempotencyKey(command.idempotencyKey()));
        if (existing.isPresent()) {
            return replayInitiation(existing.get(), command);
        }

        String effectiveOrderId = effectiveOrderId(command);
        List<String> requestedOrderIds = requestedOrderIds(command);
        if (requestedOrderIds.isEmpty()) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND,
                    "A payment requires an orderId or a list of orderIds");
        }

        List<OrderQueryPort.OrderSummary> orders = requestedOrderIds.stream()
                .map(id -> orderQueryPort.findOrderSummary(id)
                        .filter(summary -> summary.userId().equals(command.userId()))
                        .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND)))
                .toList();
        String currency = orders.get(0).currency();
        if (orders.stream().anyMatch(order -> order.currency() == null
                || !order.currency().equalsIgnoreCase(currency))) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "All orders in a payment group must use the same currency");
        }
        if (orders.stream().anyMatch(order -> order.totalAmount() == null)) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "Every order in a payment group must have a total amount");
        }
        BigDecimal totalAmount = orders.stream()
                .map(OrderQueryPort.OrderSummary::totalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String merchantId = orders.get(0).merchantId();

        // A new idempotency key must not create a second charge for an order that
        // is already paid; return the successful payment instead.
        var alreadyPaid = paymentPersistencePort.findByOrderId(effectiveOrderId).stream()
                .filter(p -> p.getStatus() == PaymentStatus.PAID)
                .findFirst();
        if (alreadyPaid.isPresent()) {
            return new PaymentInitiation(alreadyPaid.get(), null);
        }

        boolean tokenFlow = command.paymentMethodToken() != null && !command.paymentMethodToken().isBlank();
        if (tokenFlow && command.gateway() == null) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "gateway is required when paying with a payment token");
        }
        String effectivePaymentMethodId = command.paymentMethodId();
        if (tokenFlow && (effectivePaymentMethodId == null || effectivePaymentMethodId.isBlank())) {
            effectivePaymentMethodId = "external_token";
        }
        final String resolvedPaymentMethodId = effectivePaymentMethodId;
        PaymentMethod method = (tokenFlow || resolvedPaymentMethodId == null) ? null : inTransaction(() -> {
            PaymentMethod selected = paymentMethodPersistencePort.findById(resolvedPaymentMethodId)
                    .orElseThrow(() -> new PaymentException(PaymentErrorCode.METHOD_NOT_FOUND));
            selected.ensureOwnedBy(command.userId());
            if (selected.getStatus() != PaymentMethodStatus.VERIFIED) {
                throw new PaymentException(PaymentErrorCode.METHOD_NOT_VERIFIED);
            }
            return selected;
        });

        Instant now = clock.instant();
        Money amount = Money.of(totalAmount, currency);
        Payment payment = Payment.initiate(IdGenerator.ulid(), effectiveOrderId, command.userId(),
                effectivePaymentMethodId, amount, command.gateway(), command.idempotencyKey(), now);
        Payment saved;
        try {
            saved = inTransaction(() -> {
                Payment persisted = paymentPersistencePort.save(payment);
                eventPublisher.publish(payment.pullEvents());
                return persisted;
            });
        } catch (DataIntegrityViolationException duplicateKey) {
            // Two requests with the same idempotency key raced past the initial
            // lookup. The unique payments.idempotency_key index lets exactly one
            // insert win; the loser must return the winner instead of failing.
            Payment winner = inTransaction(() -> paymentPersistencePort.findByIdempotencyKey(command.idempotencyKey()))
                    .orElseThrow(() -> duplicateKey);
            log.info("Idempotent payment initiation replayed after a concurrent insert key={} payment={}",
                    command.idempotencyKey(), winner.getPaymentId());
            return replayInitiation(winner, command);
        }

        PaymentProviderClient client = providerRouter.route(command.gateway());
        PaymentProviderClient.AuthorizationRequest authorizationRequest = new PaymentProviderClient.AuthorizationRequest(
                saved.getPaymentId(), effectiveOrderId, command.userId(),
                merchantId,
                tokenFlow ? command.paymentMethodToken().trim()
                        : (method == null ? null : method.getGatewayToken()),
                totalAmount, currency, command.idempotencyKey(), command.returnUrl());
        PaymentProviderClient.Authorization auth = client.authorize(authorizationRequest);

        if (auth.captured()) {
            Payment confirmed = confirm(new ConfirmPaymentCommand(
                    saved.getPaymentId(), auth.transactionNo(), totalAmount, currency));
            return new PaymentInitiation(confirmed, null);
        } else if (auth.declineCode() != null) {
            Payment failed = fail(new FailPaymentCommand(saved.getPaymentId(),
                    auth.declineCode(), auth.declineReason()));
            return new PaymentInitiation(failed, null);
        }
        if (auth.transactionNo() != null && !auth.transactionNo().isBlank()) {
            String savedPaymentId = saved.getPaymentId();
            saved = inTransaction(() -> {
                Payment locked = paymentPersistencePort.lockById(savedPaymentId)
                        .orElseThrow(() -> new PaymentException(
                                PaymentErrorCode.PAYMENT_NOT_FOUND));
                locked.recordTransactionNo(auth.transactionNo(), clock.instant());
                return paymentPersistencePort.save(locked);
            });
        }
        return new PaymentInitiation(saved, auth.authUrl(), auth.clientSecret());
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Payment sync(String paymentId, String userId) {
        Payment payment = inTransaction(() -> required(paymentId));
        if (!payment.getUserId().equals(userId)) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_FORBIDDEN);
        }
        if (payment.getStatus() == com.aionn.payment.domain.valueobject.PaymentStatus.PAID
                || payment.getStatus().isTerminal()) {
            return payment;
        }
        PaymentProviderClient.ProviderStatus status = providerRouter.route(payment.getGateway())
                .fetchStatus(payment.getTransactionNo());
        if (status == null || status.status() == null) {
            return payment;
        }
        if ("succeeded".equals(status.status())) {
            return confirm(new ConfirmPaymentCommand(
                    paymentId,
                    status.transactionNo() == null ? payment.getTransactionNo() : status.transactionNo(),
                    status.amount() == null ? payment.getAmount().amount() : status.amount(),
                    status.currency() == null ? payment.getAmount().currency() : status.currency()));
        }
        if ("requires_payment_method".equals(status.status())
                || "canceled".equals(status.status())) {
            return fail(new FailPaymentCommand(
                    paymentId,
                    status.errorCode() == null ? "STRIPE_PAYMENT_FAILED" : status.errorCode(),
                    status.errorReason() == null ? "Payment was not completed" : status.errorReason()));
        }
        return payment;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Payment cancel(String paymentId, String userId, String reason) {
        String failureReason = reason == null || reason.isBlank()
                ? "Customer did not complete the payment authentication"
                : reason;
        return cancelPendingPayment(paymentId, userId, "PAYMENT_ABANDONED", failureReason);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int cancelPendingForOrder(String orderId, String reasonCode, String reason) {
        List<Payment> pending = inTransaction(() -> paymentPersistencePort.findByOrderId(orderId)).stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.INITIATED
                        || payment.getStatus() == PaymentStatus.PROCESSING)
                .toList();
        String errorCode = reasonCode == null || reasonCode.isBlank()
                ? "PAYMENT_ABANDONED"
                : reasonCode;
        String failureReason = reason == null || reason.isBlank()
                ? "Order cancelled"
                : reason;
        int failed = 0;
        for (Payment payment : pending) {
            Payment result = cancelPendingPayment(payment.getPaymentId(), payment.getUserId(),
                    errorCode, failureReason);
            if (result.getStatus() == PaymentStatus.FAILED) {
                failed++;
            }
        }
        return failed;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Payment expirePendingPayment(String paymentId) {
        Payment current = inTransaction(() -> required(paymentId));
        if (current.getStatus() == PaymentStatus.PAID || current.getStatus().isTerminal()) {
            return current;
        }
        String timeoutReason = "Payment was not completed before timeout";
        if (current.getTransactionNo() == null || current.getTransactionNo().isBlank()) {
            return fail(new FailPaymentCommand(paymentId, "PAYMENT_TIMEOUT", timeoutReason));
        }
        PaymentProviderClient provider = providerRouter.route(current.getGateway());
        if (provider.supportsCancellation()) {
            Payment synced = sync(paymentId, current.getUserId());
            if (synced.getStatus() == PaymentStatus.PAID || synced.getStatus().isTerminal()) {
                return synced;
            }
            boolean stopped = provider.cancel(synced.getTransactionNo());
            if (!stopped) {
                return synced;
            }
            return fail(new FailPaymentCommand(paymentId, "PAYMENT_TIMEOUT", timeoutReason));
        }
        if (provider.localExpiryWindow() != null) {
            Instant expiresAt = current.getCreatedAt().plus(provider.localExpiryWindow());
            if (clock.instant().isBefore(expiresAt)) {
                return current;
            }
            return fail(new FailPaymentCommand(paymentId, "PAYMENT_TIMEOUT", timeoutReason));
        }
        return current;
    }

    private Payment cancelPendingPayment(String paymentId, String userId, String errorCode,
            String failureReason) {
        // Reconcile with the gateway first; the customer may have completed the
        // 3D Secure challenge even though the client reported an error.
        Payment current = sync(paymentId, userId);
        if (current.getStatus() == PaymentStatus.PAID || current.getStatus().isTerminal()) {
            return current;
        }
        PaymentProviderClient provider = providerRouter.route(current.getGateway());
        if (provider.supportsCancellation()
                && (current.getTransactionNo() == null || current.getTransactionNo().isBlank())) {
            // The provider authorization is still in flight and has no provider
            // reference we can cancel yet. Failing the row now would let a later
            // capture succeed without reaching the order refund path, so keep the
            // compensation task pending and retry once the reference is stored.
            throw new PaymentException(PaymentErrorCode.PAYMENT_GATEWAY_ERROR,
                    "Payment initiation is still in flight; retry cancellation");
        }
        boolean stopped = provider.cancel(current.getTransactionNo());
        if (!stopped) {
            // The provider may still capture (already succeeded or not cancellable).
            // Leave the payment pending and let reconciliation/webhooks decide.
            return current;
        }
        return fail(new FailPaymentCommand(paymentId, errorCode, failureReason));
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Payment confirm(ConfirmPaymentCommand command) {
        Payment existing = inTransaction(() -> required(command.paymentId()));
        validateCapturedAmount(existing, command);
        if (existing.getStatus().name().equals("PAID")) {
            return existing;
        }
        Confirmation confirmation = inTransaction(() -> confirmInTransaction(command));
        Payment payment = confirmation.payment();
        if (!confirmation.transitioned()) {
            // A concurrent webhook already marked this payment PAID and wrote the
            // CREDIT ledger entry. Do not attach/publish a second captured event.
            return payment;
        }
        Payment current = payment;
        try {
            String invoiceUrl = invoiceStorage.storeInvoiceUrl(payment.getPaymentId(), payment.getOrderId());
            current = inTransaction(() -> attachInvoice(command.paymentId(), invoiceUrl));
        } catch (RuntimeException ex) {
            log.warn("Invoice attachment failed for payment {}: {}. Order capture will still be published.",
                    payment.getPaymentId(), ex.getMessage());
        }

        Payment captured = current;
        inTransaction(() -> {
            integrationEventPublisher.publishPaymentCaptured(captured.getPaymentId(), captured.getOrderId(),
                    command.transactionNo(), captured.getAmount().amount(), captured.getAmount().currency());
            return null;
        });
        return current;
    }

    private void validateCapturedAmount(Payment payment, ConfirmPaymentCommand command) {
        if (command.amount() == null || command.currency() == null
                || payment.getAmount().amount().compareTo(command.amount()) != 0
                || !payment.getAmount().currency().equalsIgnoreCase(command.currency())) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "Gateway amount or currency does not match the payment");
        }
    }

    private Confirmation confirmInTransaction(ConfirmPaymentCommand command) {
        // Row lock serialises concurrent gateway webhooks for the same payment.
        // The PAID re-check happens under the lock, so only the first caller
        // writes a CREDIT entry; the rest observe PAID and become no-ops.
        Payment payment = paymentPersistencePort.lockById(command.paymentId())
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
        if (payment.getStatus().name().equals("PAID")) {
            return new Confirmation(payment, false);
        }
        Instant now = clock.instant();
        if (payment.getStatus() == PaymentStatus.FAILED
                && "PAYMENT_TIMEOUT".equals(payment.getErrorCode())) {
            payment.markPaidAfterTimeout(command.transactionNo(), now);
        } else {
            payment.markPaid(command.transactionNo(), now);
        }
        Payment saved = paymentPersistencePort.save(payment);
        eventPublisher.publish(payment.pullEvents());

        TransactionLedger entry = TransactionLedger.record(IdGenerator.ulid(),
                saved.getPaymentId(), saved.getAmount(), LedgerEntryType.CREDIT,
                saved.getGateway().name(), command.transactionNo(), now);
        transactionLedgerPersistencePort.save(entry);
        eventPublisher.publish(entry.pullEvents());

        return new Confirmation(saved, true);
    }

    private Payment attachInvoice(String paymentId, String invoiceUrl) {
        Payment payment = required(paymentId);
        payment.attachInvoice(invoiceUrl, clock.instant());
        Payment saved = paymentPersistencePort.save(payment);
        eventPublisher.publish(payment.pullEvents());
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Payment fail(FailPaymentCommand command) {
        return inTransaction(() -> failInTransaction(command));
    }

    private Payment failInTransaction(FailPaymentCommand command) {
        // Lock the row for the same reason confirmInTransaction does: a failure
        // webhook racing a capture must not overwrite PAID with FAILED.
        Payment payment = paymentPersistencePort.lockById(command.paymentId())
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
        if (payment.getStatus().name().equals("FAILED") || payment.getStatus().name().equals("PAID")
                || payment.getStatus().name().equals("REFUNDED")) {
            return payment;
        }
        Instant now = clock.instant();
        payment.markFailed(command.errorCode(), command.reason(), now);
        Payment saved = paymentPersistencePort.save(payment);
        eventPublisher.publish(payment.pullEvents());
        integrationEventPublisher.publishPaymentFailed(saved.getPaymentId(), saved.getOrderId(),
                command.errorCode(), command.reason());
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Payment refund(RefundPaymentCommand command) {
        if (command.amount() == null || command.amount().signum() <= 0
                || command.currency() == null || command.currency().isBlank()) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "Refund amount and currency are required");
        }
        Money refund = Money.of(command.amount(), command.currency());
        RefundPreparation preparation = inTransaction(() -> prepareRefund(command, refund));
        if (preparation.completedPayment() != null) {
            return preparation.completedPayment();
        }
        Payment payment = preparation.payment();

        PaymentProviderClient client = providerRouter.route(payment.getGateway());
        PaymentProviderClient.Refund providerRefund = client.refund(new PaymentProviderClient.RefundRequest(
                payment.getPaymentId(), payment.getTransactionNo(), command.amount(), command.currency(),
                command.reason(), command.idempotencyKey(),
                payment.getPaidAt() != null ? payment.getPaidAt() : payment.getCreatedAt()));
        if (!providerRefund.accepted()) {
            inTransaction(() -> {
                refundOperationPersistencePort.save(preparation.operation().failed(
                        providerRefund.declineReason(), clock.instant()));
                return null;
            });
            throw new PaymentException(PaymentErrorCode.PAYMENT_GATEWAY_ERROR,
                    "Refund declined: " + providerRefund.declineReason());
        }

        String refundId = providerRefund.refundTransactionNo() != null
                ? providerRefund.refundTransactionNo()
                : "refund-" + IdGenerator.ulid();
        Payment saved = inTransaction(() -> persistRefund(command, refund, refundId, preparation.operation()));

        return saved;
    }

    public Payment get(String paymentId) {
        return inTransaction(() -> required(paymentId));
    }

    public Payment getForUser(String paymentId, String userId) {
        Payment payment = inTransaction(() -> required(paymentId));
        if (!payment.getUserId().equals(userId)) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND);
        }
        return payment;
    }

    public List<Payment> listByOrderId(String orderId) {
        return inTransaction(() -> paymentPersistencePort.findByOrderId(orderId));
    }





    public AdminPaymentPage listAdmin(String status, String gateway, String search,
            Instant from, Instant to, int page, int size) {
        String statusFilter = status == null ? "" : status.trim().toUpperCase();
        String gatewayFilter = gateway == null ? "" : gateway.trim();
        String searchFilter = search == null ? "" : search.trim();
        Instant start = from != null ? from : Instant.EPOCH;
        Instant end = to != null ? to : clock.instant().plusSeconds(86_400);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        List<Payment> content = paymentPersistencePort.searchAdmin(
                statusFilter, gatewayFilter, searchFilter, start, end, safePage, safeSize);
        long total = paymentPersistencePort.countAdmin(
                statusFilter, gatewayFilter, searchFilter, start, end);
        return new AdminPaymentPage(content, safePage, safeSize, total);
    }

    public record AdminPaymentPage(List<Payment> content, int page, int size, long totalElements) {
    }

    public boolean isRefundEligible(Payment payment) {
        if (payment == null || payment.getStatus() != PaymentStatus.PAID) {
            return false;
        }
        BigDecimal remaining = payment.getAmount().amount()
                .subtract(payment.getRefundedAmount().amount());
        if (remaining.signum() <= 0) {
            return false;
        }
        boolean cancelled = orderQueryPort.findOrderSummary(payment.getOrderId())
                .map(order -> "CANCELLED".equalsIgnoreCase(order.status())
                        || "REJECTED".equalsIgnoreCase(order.status()))
                .orElse(false);
        return cancelled || orderQueryPort.hasApprovedReturnForOrder(payment.getOrderId());
    }

    private RefundPreparation prepareRefund(RefundPaymentCommand command, Money refund) {
        if (command.idempotencyKey() == null || command.idempotencyKey().isBlank()
                || command.idempotencyKey().length() > 100) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT, "A valid refund idempotency key is required");
        }
        Payment payment = paymentPersistencePort.lockById(command.paymentId())
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
        RefundOperation existing = refundOperationPersistencePort.findByIdempotencyKey(command.idempotencyKey())
                .orElse(null);
        if (existing != null) {
            ensureSameRefund(existing, command);
            if (existing.status() == RefundOperation.Status.SUCCEEDED) {
                return new RefundPreparation(payment, existing, payment);
            }
            if (existing.status() == RefundOperation.Status.FAILED) {
                // Compensation retries reuse the same idempotency key. A previous
                // gateway failure must not permanently block the retry.
                RefundOperation retry = new RefundOperation(
                        existing.idempotencyKey(), existing.paymentId(), existing.amount(),
                        existing.currency(), existing.reason(), RefundOperation.Status.PENDING,
                        null, null, existing.createdAt(), clock.instant());
                return new RefundPreparation(
                        payment, refundOperationPersistencePort.save(retry), null);
            }
            return new RefundPreparation(payment, existing, null);
        }
        if (payment.getStatus() != PaymentStatus.PAID) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_NOT_PAID);
        }
        if (command.adminInitiated() && !isRefundEligible(payment)) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_REFUND_NOT_ALLOWED);
        }
        if (!payment.getAmount().currency().equalsIgnoreCase(refund.currency())) {
            throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                    "Refund currency does not match the payment");
        }
        BigDecimal remaining = payment.getAmount().amount()
                .subtract(payment.getRefundedAmount().amount())
                .subtract(refundOperationPersistencePort.sumReservedAmount(payment.getPaymentId()));
        if (refund.amount().compareTo(remaining) > 0) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_AMOUNT_EXCEEDED,
                    "Requested " + refund.amount() + " but only " + remaining + " remains");
        }
        Instant now = clock.instant();
        RefundOperation operation = new RefundOperation(command.idempotencyKey(), command.paymentId(),
                refund.amount(), refund.currency(), command.reason(), RefundOperation.Status.PENDING,
                null, null, now, now);
        return new RefundPreparation(payment, refundOperationPersistencePort.save(operation), null);
    }

    private void ensureSameRefund(RefundOperation existing, RefundPaymentCommand command) {
        boolean sameOperation = existing.paymentId().equals(command.paymentId())
                && existing.amount().compareTo(command.amount()) == 0
                && existing.currency().equalsIgnoreCase(command.currency());
        // A failed attempt may be retried with an updated reason; the idempotency
        // key identifies the refund operation, not the wording of its reason.
        boolean sameReason = existing.status() == RefundOperation.Status.FAILED
                || existing.reason().equals(command.reason());
        if (!sameOperation || !sameReason) {
            throw new PaymentException(PaymentErrorCode.REFUND_IDEMPOTENCY_CONFLICT);
        }
    }

    private Payment persistRefund(RefundPaymentCommand command, Money refund, String refundId,
            RefundOperation operation) {
        Payment payment = paymentPersistencePort.lockById(command.paymentId())
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
        // Another request with the same idempotency key may have completed while
        // this one was waiting on the gateway. Re-read under the payment lock so
        // the refund is applied to the ledger only once.
        RefundOperation latest = refundOperationPersistencePort
                .findByIdempotencyKey(command.idempotencyKey())
                .orElse(operation);
        if (latest.status() == RefundOperation.Status.SUCCEEDED) {
            return payment;
        }
        Instant now = clock.instant();
        payment.refund(refundId, refund, command.reason(), now);
        Payment saved = paymentPersistencePort.save(payment);
        eventPublisher.publish(payment.pullEvents());

        TransactionLedger entry = TransactionLedger.record(IdGenerator.ulid(),
                saved.getPaymentId(), refund, LedgerEntryType.DEBIT,
                saved.getGateway().name(), refundId, now);
        transactionLedgerPersistencePort.save(entry);
        eventPublisher.publish(entry.pullEvents());
        integrationEventPublisher.publishPaymentRefunded(saved.getPaymentId(), saved.getOrderId(),
                refundId, command.amount(), command.currency(), command.reason());
        refundOperationPersistencePort.save(operation.succeeded(refundId, now));
        return saved;
    }

    private record RefundPreparation(Payment payment, RefundOperation operation, Payment completedPayment) {
    }

    private record Confirmation(Payment payment, boolean transitioned) {
    }

    private PaymentInitiation replayInitiation(Payment priorPayment, InitiatePaymentCommand command) {
        boolean sameMethod = command.paymentMethodId() == null
                ? priorPayment.getPaymentMethodId() == null
                : command.paymentMethodId().equals(priorPayment.getPaymentMethodId());
        if (!priorPayment.getOrderId().equals(effectiveOrderId(command))
                || !priorPayment.getUserId().equals(command.userId())
                || priorPayment.getGateway() != command.gateway()
                || !sameMethod) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_DUPLICATE,
                    "Idempotency key was already used with a different payment request");
        }
        PaymentInitiationHandoff handoff = replayHandoff(priorPayment, command);
        return new PaymentInitiation(priorPayment, handoff.redirectUrl(), handoff.clientSecret());
    }

    private PaymentInitiationHandoff replayHandoff(Payment priorPayment, InitiatePaymentCommand command) {
        boolean pending = priorPayment.getStatus() == PaymentStatus.INITIATED
                || priorPayment.getStatus() == PaymentStatus.PROCESSING;
        if (!pending) {
            return PaymentInitiationHandoff.NONE;
        }
        // A lost response to a pending VNPay initiation is retried with the same idempotency
        // key; rebuild the signed payment URL for the same payment instead of returning null.
        if (priorPayment.getGateway() == PaymentGatewayKind.VNPAY) {
            PaymentProviderClient.Authorization auth = providerRouter.route(PaymentGatewayKind.VNPAY)
                    .authorize(new PaymentProviderClient.AuthorizationRequest(
                            priorPayment.getPaymentId(),
                            priorPayment.getOrderId(),
                            priorPayment.getUserId(),
                            null,
                            null,
                            priorPayment.getAmount().amount(),
                            priorPayment.getAmount().currency(),
                            command.idempotencyKey(),
                            command.returnUrl()));
            return new PaymentInitiationHandoff(auth == null ? null : auth.authUrl(), null);
        }
        if (priorPayment.getGateway() == PaymentGatewayKind.STRIPE
                && priorPayment.getTransactionNo() != null
                && !priorPayment.getTransactionNo().isBlank()) {
            PaymentProviderClient.Authorization auth = providerRouter.route(PaymentGatewayKind.STRIPE)
                    .replayAuthorization(priorPayment.getTransactionNo());
            return auth == null ? PaymentInitiationHandoff.NONE
                    : new PaymentInitiationHandoff(auth.authUrl(), auth.clientSecret());
        }
        return PaymentInitiationHandoff.NONE;
    }

    private record PaymentInitiationHandoff(String redirectUrl, String clientSecret) {
        private static final PaymentInitiationHandoff NONE = new PaymentInitiationHandoff(null, null);
    }

    private static String effectiveOrderId(InitiatePaymentCommand command) {
        return command.groupId() != null && !command.groupId().isBlank()
                ? command.groupId().trim()
                : command.orderId();
    }

    private static List<String> requestedOrderIds(InitiatePaymentCommand command) {
        if (command.orderIds() != null && !command.orderIds().isEmpty()) {
            return command.orderIds().stream()
                    .filter(id -> id != null && !id.isBlank())
                    .map(String::trim)
                    .distinct()
                    .toList();
        }
        return command.orderId() == null || command.orderId().isBlank()
                ? List.of()
                : List.of(command.orderId().trim());
    }

    private <T> T inTransaction(Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }

    Payment required(String paymentId) {
        return paymentPersistencePort.findById(paymentId)
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
    }
}
