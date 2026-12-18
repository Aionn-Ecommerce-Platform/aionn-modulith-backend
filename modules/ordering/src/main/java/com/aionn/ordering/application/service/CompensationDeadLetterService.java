package com.aionn.ordering.application.service;

import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.CompensationTaskPort.DeadLetterTask;
import com.aionn.ordering.domain.exception.OrderingErrorCode;
import com.aionn.ordering.domain.exception.OrderingException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CompensationDeadLetterService {

    private static final int MAX_PAGE_SIZE = 100;

    private final CompensationTaskPort taskPort;

    @Transactional(readOnly = true)
    public DeadLetterPage list(int page, int size) {
        if (page < 0) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "page must be greater than or equal to zero");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        long offset = (long) page * size;
        if (offset > Integer.MAX_VALUE) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "page and size produce an unsupported offset");
        }
        return new DeadLetterPage(
                taskPort.findDeadLetters(size, (int) offset),
                page, size, taskPort.countDeadLetters());
    }

    @Transactional
    public void requeue(String taskId) {
        if (taskId == null || taskId.isBlank()) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "taskId must not be blank");
        }
        if (!taskPort.requeueDeadLetter(taskId)) {
            throw new OrderingException(OrderingErrorCode.COMPENSATION_TASK_NOT_FOUND,
                    "Dead-letter compensation task not found: " + taskId);
        }
    }

    public record DeadLetterPage(List<DeadLetterTask> content, int page, int size,
            long totalElements) {
        public DeadLetterPage {
            content = List.copyOf(content);
        }
    }
}
