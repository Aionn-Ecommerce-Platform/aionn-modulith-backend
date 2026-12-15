package com.aionn.ordering.infrastructure.scheduling;

import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.application.port.out.integration.OrderingIntegrationEventPublisherPort;
import com.aionn.ordering.application.service.OrderCancellationOrchestrator;
import com.aionn.ordering.domain.exception.OrderingErrorCode;
import com.aionn.ordering.domain.exception.OrderingException;
import com.aionn.ordering.domain.model.Order;
import com.aionn.ordering.domain.valueobject.OrderStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderAutoCancelWorker {

    private final OrderPersistencePort orderPersistencePort;
    private final EventPublisher eventPublisher;
    private final OrderingIntegrationEventPublisherPort integrationEventPublisher;
    private final OrderCancellationOrchestrator cancellationOrchestrator;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public void cancelOneExpired(String orderId) {
        List<CompensationTaskPort.Task> cancellationTasks = transactionTemplate.execute(status -> {
            Order order = orderPersistencePort.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new OrderingException(OrderingErrorCode.ORDER_NOT_FOUND));
            if (order.getStatus() != OrderStatus.PENDING) {
                log.info("Auto-cancel skipped order {} because it is now {}", orderId,
                        order.getStatus());
                return List.<CompensationTaskPort.Task>of();
            }
            order.autoCancel("PAYMENT_TIMEOUT", clock.instant());
            Order saved = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            integrationEventPublisher.publishOrderCancelled(saved.getOrderId(), "PAYMENT_TIMEOUT",
                    "Payment timeout", OrderingIntegrationEventPublisherPort.CancellationKind.AUTO_CANCELLED);
            return cancellationOrchestrator.scheduleCancellation(
                    saved, "PAYMENT_TIMEOUT", "Payment timeout", "auto-cancel", true);
        });
        cancellationOrchestrator.executeScheduledCancellation(cancellationTasks);
    }
}
