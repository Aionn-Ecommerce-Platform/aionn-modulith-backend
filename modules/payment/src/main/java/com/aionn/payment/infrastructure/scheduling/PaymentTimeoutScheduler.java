package com.aionn.payment.infrastructure.scheduling;

import com.aionn.payment.application.port.out.PaymentPersistencePort;
import com.aionn.payment.application.port.out.PaymentProviderRouter;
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

    @Scheduled(fixedDelayString = "${payment.timeout.delay-ms:60000}")
    @SchedulerLock(name = "payment-timeout", lockAtMostFor = "PT10M", lockAtLeastFor = "PT55S")
    public void run() {
        try {
            Instant cutoff = clock.instant().minus(Duration.ofMinutes(properties.timeoutMinutes()));
            List<String> paymentIds = paymentPersistencePort.findExpirablePendingIds(
                    cutoff, providerRouter.timeoutableGateways(), properties.batchSize());
            int expired = 0;
            for (String paymentId : paymentIds) {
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
            log.error("Payment timeout sweep failed", ex);
        }
    }
}
