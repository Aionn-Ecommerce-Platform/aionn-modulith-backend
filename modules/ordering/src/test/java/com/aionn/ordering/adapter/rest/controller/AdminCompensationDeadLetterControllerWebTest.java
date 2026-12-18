package com.aionn.ordering.adapter.rest.controller;

import com.aionn.ordering.adapter.rest.exception.OrderingExceptionHandler;
import com.aionn.ordering.application.port.out.CompensationTaskPort.DeadLetterTask;
import com.aionn.ordering.application.port.out.CompensationTaskPort.Type;
import com.aionn.ordering.application.service.CompensationDeadLetterService;
import com.aionn.ordering.domain.exception.OrderingErrorCode;
import com.aionn.ordering.domain.exception.OrderingException;
import com.aionn.platform.infrastructure.config.JacksonMapperFactory;
import com.aionn.platform.web.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AdminCompensationDeadLetterControllerWebTest {

    @Mock
    private CompensationDeadLetterService deadLetterService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        AdminCompensationDeadLetterController controller =
                new AdminCompensationDeadLetterController(deadLetterService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new OrderingExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(
                        JacksonMapperFactory.create()))
                .build();
    }

    @Test
    void listReturnsDeadLetterPage() throws Exception {
        var task = new DeadLetterTask("refund:order-1:pay-1", Type.REFUND, "pay-1", "user-1",
                "order-1", "carrier return", 10, new BigDecimal("120000"), "VND",
                "Payment not found", Instant.parse("2026-08-04T10:00:00Z"),
                Instant.parse("2026-08-05T10:00:00Z"));
        when(deadLetterService.list(0, 20))
                .thenReturn(new CompensationDeadLetterService.DeadLetterPage(List.of(task), 0, 20, 1));

        mockMvc.perform(get("/api/v1/admin/ordering/compensation/dead-letters"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].taskId").value("refund:order-1:pay-1"))
                .andExpect(jsonPath("$.data.content[0].taskType").value("REFUND"))
                .andExpect(jsonPath("$.data.content[0].lastError").value("Payment not found"));
    }

    @Test
    void requeueReturnsSuccessAndMissingTaskReturnsNotFound() throws Exception {
        mockMvc.perform(post("/api/v1/admin/ordering/compensation/dead-letters/task-1/requeue"))
                .andExpect(status().isOk());
        verify(deadLetterService).requeue("task-1");

        doThrow(new OrderingException(OrderingErrorCode.COMPENSATION_TASK_NOT_FOUND,
                "Dead-letter compensation task not found: missing"))
                .when(deadLetterService).requeue("missing");

        mockMvc.perform(post("/api/v1/admin/ordering/compensation/dead-letters/missing/requeue"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.data.errorCode").value("ORD_203"));
    }

    @Test
    void endpointRequiresSystemAdministratorAuthority() {
        PreAuthorize authorization =
                AdminCompensationDeadLetterController.class.getAnnotation(PreAuthorize.class);
        assertThat(authorization).isNotNull();
        assertThat(authorization.value()).isEqualTo("hasAuthority('ROLE_SYSTEM_ADMIN')");
    }
}
