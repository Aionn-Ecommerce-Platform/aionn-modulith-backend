package com.aionn.ucpcommerce.adapter.event;

import com.aionn.contracts.event.ordering.OrderApprovedIntegrationEvent;
import com.aionn.contracts.event.ordering.OrderCancelledIntegrationEvent;
import com.aionn.contracts.event.ordering.OrderCompletedIntegrationEvent;
import com.aionn.contracts.event.ordering.OrderPlacedIntegrationEvent;
import com.aionn.contracts.event.ordering.OrderShippedIntegrationEvent;
import com.aionn.ucpcommerce.config.UcpInternalProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class UcpOrderEventForwarder {

    private final RestClient ucpEventRestClient;
    private final UcpInternalProperties properties;

    @EventListener
    public void onOrderPlaced(OrderPlacedIntegrationEvent event) {
        send(new OrderEvent(event.eventId(), "order.placed", event.orderId(), event.occurredAt(),
                Map.of("status", "PLACED",
                        "total_amount", event.totalAmount() != null ? event.totalAmount() : 0,
                        "currency", event.currency() != null ? event.currency() : "")));
    }

    @EventListener
    public void onOrderApproved(OrderApprovedIntegrationEvent event) {
        send(new OrderEvent(event.eventId(), "order.approved", event.orderId(), event.occurredAt(),
                Map.of("status", "APPROVED",
                        "payment_id", event.paymentId() != null ? event.paymentId() : "")));
    }

    @EventListener
    public void onOrderShipped(OrderShippedIntegrationEvent event) {
        send(new OrderEvent(event.eventId(), "order.shipped", event.orderId(), event.occurredAt(),
                Map.of("status", "SHIPPED",
                        "shipment_id", event.shipmentId() != null ? event.shipmentId() : "")));
    }

    @EventListener
    public void onOrderCompleted(OrderCompletedIntegrationEvent event) {
        send(new OrderEvent(event.eventId(), "order.completed", event.orderId(), event.occurredAt(),
                Map.of("status", "COMPLETED")));
    }

    @EventListener
    public void onOrderCancelled(OrderCancelledIntegrationEvent event) {
        send(new OrderEvent(event.eventId(), "order.cancelled", event.orderId(), event.occurredAt(),
                Map.of("status", "CANCELLED",
                        "reason_code", event.reasonCode() != null ? event.reasonCode() : "",
                        "reason", event.reason() != null ? event.reason() : "")));
    }

    private void send(OrderEvent event) {
        String url = properties.getEventUrl();
        if (url == null || url.isBlank()) {
            return;
        }
        ucpEventRestClient.post()
                .uri(url)
                .header("X-Internal-Token", properties.getToken())
                .body(event)
                .retrieve()
                .toBodilessEntity();
        log.debug("Forwarded {} for order {} to UCP", event.eventType(), event.orderId());
    }

    public record OrderEvent(String eventId, String eventType, String orderId, Instant occurredAt,
            Map<String, Object> payload) {
    }
}
