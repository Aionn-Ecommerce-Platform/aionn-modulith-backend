package com.aionn.payment.infrastructure.integration.listener;

import com.aionn.contracts.event.ordering.OrderCancelledIntegrationEvent;
import com.aionn.payment.application.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderCancelledPaymentListener {

    private final PaymentService paymentService;

    @EventListener
    public void on(OrderCancelledIntegrationEvent event) {
        try {
            paymentService.cancelPendingForOrder(event.orderId(), event.reasonCode(), event.reason());
        } catch (RuntimeException ex) {
            log.error("Could not cancel pending payments for cancelled order {}", event.orderId(), ex);
            throw ex;
        }
    }
}
