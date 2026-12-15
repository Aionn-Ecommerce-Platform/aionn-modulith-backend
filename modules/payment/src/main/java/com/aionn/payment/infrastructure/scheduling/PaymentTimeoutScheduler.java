package com.aionn.payment.infrastructure.scheduling;

import com.aionn.payment.application.port.out.PaymentPersistencePort;
import com.aionn.payment.application.port.out.PaymentPersistencePort.ExpirablePayment;
import com.aionn.payment.application.port.out.PaymentProviderRouter;
import com.aionn.payment.application.port.out.observability.PaymentMetricsPort;
import com.aionn.payment.infrastructure.config.properties.PaymentTimeoutProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "payment.timeout", name = "enabled", havingValue = "true")
public class PaymentTimeoutScheduler {

    private final PaymentPersistencePort paymentPersistencePort;
    private final PaymentProviderRouter providerRouter;
    private final PaymentTimeoutWorker worker;
    private final PaymentTimeoutProperties properties;
    private final Clock clock;
    private final PaymentMetricsPort metrics;

    private Instant cursorCreatedAt;
    private String cursorPaymentId;

    @Scheduled(fixedDelayString = "${payment.timeout.delay-ms:60000}")
    @SchedulerLock(name = "payment-timeout", lockAtMostFor = "PT10M", lockAtLeastFor = "PT55S")
    public void run() {
        try {
            Instant cutoff = clock.instant().minus(Duration.ofMinutes(properties.timeoutMinutes()));
            int batchSize = Math.max(1, properties.batchSize());
            List<ExpirablePayment> payments = paymentPersistencePort.findExpirablePending(
                    cutoff, providerRouter.timeoutableGateways(),
                    cursorCreatedAt, cursorPaymentId, batchSize);
            if (payments.size() < batchSize) {
                cursorCreatedAt = null;
                cursorPaymentId = null;
            } else {
                ExpirablePayment last = payments.getLast();
                cursorCreatedAt = last.createdAt();
                cursorPaymentId = last.paymentId();
            }
            int expired = 0;
            for (ExpirablePayment payment : payments) {
                String paymentId = payment.paymentId();
                try {
                    if (worker.expireOne(paymentId)) {
                        expired++;
                    }
                } catch (RuntimeException ex) {
                    log.warn("Skip payment timeout for {}: {}", paymentId, ex.getMessage());
                }
            }
            if (expired > 0) {
                log.info("Timed out {} payment(s) older than {} minutes",
                        expired, properties.timeoutMinutes());
            }
        } catch (Exception ex) {
            metrics.timeoutOutcome("unknown", "error");
            log.error("Payment timeout sweep failed", ex);
        }
    }
}
