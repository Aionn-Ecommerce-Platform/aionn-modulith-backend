package com.aionn.ordering.application.service;

import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.CompensationTaskPort.DeadLetterTask;
import com.aionn.ordering.application.port.out.CompensationTaskPort.Type;
import com.aionn.ordering.domain.exception.OrderingErrorCode;
import com.aionn.ordering.domain.exception.OrderingException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CompensationDeadLetterServiceTest {

    private final CompensationTaskPort taskPort = mock(CompensationTaskPort.class);
    private final CompensationDeadLetterService service = new CompensationDeadLetterService(taskPort);

    @Test
    void listsAValidatedBoundedPage() {
        var task = new DeadLetterTask("task-1", Type.REFUND, "pay-1", "user-1", "order-1",
                "carrier return", 10, new BigDecimal("120000"), "VND", "Payment not found",
                Instant.parse("2026-08-04T10:00:00Z"), Instant.parse("2026-08-05T10:00:00Z"));
        when(taskPort.findDeadLetters(20, 40)).thenReturn(List.of(task));
        when(taskPort.countDeadLetters()).thenReturn(41L);

        var page = service.list(2, 20);

        assertThat(page.content()).containsExactly(task);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalElements()).isEqualTo(41);
        verify(taskPort).findDeadLetters(20, 40);
    }

    @Test
    void rejectsUnboundedPagination() {
        assertThatThrownBy(() -> service.list(-1, 20))
                .isInstanceOf(OrderingException.class)
                .extracting(ex -> ((OrderingException) ex).getErrorCode())
                .isEqualTo(OrderingErrorCode.INVALID_ARGUMENT.getCode());
        assertThatThrownBy(() -> service.list(0, 0)).isInstanceOf(OrderingException.class);
        assertThatThrownBy(() -> service.list(0, 101)).isInstanceOf(OrderingException.class);
        assertThatThrownBy(() -> service.list(21_474_837, 100)).isInstanceOf(OrderingException.class);
    }

    @Test
    void requeuesOnlyAnExistingDeadLetter() {
        when(taskPort.requeueDeadLetter("task-1")).thenReturn(true);

        service.requeue("task-1");

        verify(taskPort).requeueDeadLetter("task-1");
    }

    @Test
    void rejectsBlankOrMissingDeadLetterTask() {
        assertThatThrownBy(() -> service.requeue(" "))
                .isInstanceOf(OrderingException.class)
                .extracting(ex -> ((OrderingException) ex).getErrorCode())
                .isEqualTo(OrderingErrorCode.INVALID_ARGUMENT.getCode());

        when(taskPort.requeueDeadLetter("missing")).thenReturn(false);
        assertThatThrownBy(() -> service.requeue("missing"))
                .isInstanceOf(OrderingException.class)
                .extracting(ex -> ((OrderingException) ex).getErrorCode())
                .isEqualTo(OrderingErrorCode.COMPENSATION_TASK_NOT_FOUND.getCode());
    }
}
