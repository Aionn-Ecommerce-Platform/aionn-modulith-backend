package com.aionn.ordering.application.service;

import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.ShippingGateway;
import com.aionn.ordering.domain.model.OrderReturn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderReturnOrchestratorTest {

    @Mock
    private CompensationTaskPort compensationTaskPort;
    @Mock
    private ShippingGateway shippingGateway;

    private OrderReturnOrchestrator orchestrator() {
        return new OrderReturnOrchestrator(compensationTaskPort, shippingGateway);
    }

    @Test
    void schedulesDurableReturnPickupTask() {
        OrderReturn orderReturn = mock(OrderReturn.class);
        when(orderReturn.getReturnId()).thenReturn("return-1");
        when(orderReturn.getUserId()).thenReturn("user-1");
        when(orderReturn.getOrderId()).thenReturn("order-1");

        orchestrator().scheduleReturnPickup(orderReturn);

        ArgumentCaptor<CompensationTaskPort.Task> captor =
                ArgumentCaptor.forClass(CompensationTaskPort.Task.class);
        verify(compensationTaskPort).enqueue(captor.capture());
        CompensationTaskPort.Task task = captor.getValue();
        assertThat(task.taskId()).isEqualTo("return-pickup:return-1");
        assertThat(task.type()).isEqualTo(CompensationTaskPort.Type.RETURN_PICKUP_CREATE);
        assertThat(task.resourceId()).isEqualTo("return-1");
        assertThat(task.orderId()).isEqualTo("order-1");
    }

    @Test
    void executesPickupAndMarksTaskCompleted() {
        CompensationTaskPort.Task task = new CompensationTaskPort.Task(
                "return-pickup:return-1", CompensationTaskPort.Type.RETURN_PICKUP_CREATE,
                "return-1", "user-1", "order-1", "return-approved", 0);
        when(compensationTaskPort.findById("return-pickup:return-1"))
                .thenReturn(Optional.of(task));

        orchestrator().executeReturnPickup("return-1");

        verify(shippingGateway).createReturnPickup("return-1");
        verify(compensationTaskPort).markCompleted("return-pickup:return-1");
    }

    @Test
    void leavesTaskPendingWhenShippingPickupFails() {
        CompensationTaskPort.Task task = new CompensationTaskPort.Task(
                "return-pickup:return-1", CompensationTaskPort.Type.RETURN_PICKUP_CREATE,
                "return-1", "user-1", "order-1", "return-approved", 0);
        when(compensationTaskPort.findById("return-pickup:return-1"))
                .thenReturn(Optional.of(task));
        doThrow(new RuntimeException("shipping down"))
                .when(shippingGateway).createReturnPickup("return-1");

        orchestrator().executeReturnPickup("return-1");

        verify(compensationTaskPort, never()).markCompleted("return-pickup:return-1");
    }

    @Test
    void skipsAlreadyCompletedPickupTask() {
        when(compensationTaskPort.findById("return-pickup:return-1"))
                .thenReturn(Optional.empty());

        orchestrator().executeReturnPickup("return-1");

        verify(shippingGateway, never()).createReturnPickup(any());
    }
}
