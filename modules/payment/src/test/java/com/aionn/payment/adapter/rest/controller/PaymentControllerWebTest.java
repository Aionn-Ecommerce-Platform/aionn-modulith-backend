package com.aionn.payment.adapter.rest.controller;

import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.payment.adapter.rest.dto.payment.request.InitiatePaymentRequest;
import com.aionn.payment.adapter.rest.mapper.payment.PaymentDtoMapper;
import com.aionn.payment.application.port.in.payment.GetPaymentForUserInputPort;
import com.aionn.payment.application.port.in.payment.InitiatePaymentInputPort;
import com.aionn.payment.application.port.in.payment.ListPaymentsByOrderInputPort;
import com.aionn.payment.application.port.in.payment.RefundPaymentInputPort;
import com.aionn.payment.application.port.in.payment.SyncPaymentInputPort;
import com.aionn.payment.application.port.in.payment.CancelPaymentInputPort;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import org.mockito.Mockito;

import com.aionn.payment.adapter.rest.dto.payment.request.RefundRequest;
import com.aionn.payment.adapter.rest.dto.payment.response.PaymentResponse;
import com.aionn.payment.adapter.rest.exception.PaymentExceptionHandler;
import com.aionn.payment.adapter.rest.support.session.CurrentUserIdArgumentResolver;
import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payment.command.InitiatePaymentCommand;
import com.aionn.payment.application.dto.payment.command.RefundPaymentCommand;
import com.aionn.payment.application.dto.payment.result.PaymentResult;
import com.aionn.payment.domain.exception.PaymentErrorCode;
import com.aionn.payment.domain.exception.PaymentException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.aionn.platform.infrastructure.config.JacksonMapperFactory;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PaymentControllerWebTest {

    @Mock
    private InitiatePaymentInputPort initiatePaymentInputPort;
    @Mock
    private RefundPaymentInputPort refundPaymentInputPort;
    @Mock
    private GetPaymentForUserInputPort getPaymentForUserInputPort;
    @Mock
    private ListPaymentsByOrderInputPort listPaymentsByOrderInputPort;
    @Mock
    private com.aionn.payment.application.port.in.payment.ListAdminPaymentsInputPort listAdminPaymentsInputPort;
    @Mock
    private SyncPaymentInputPort syncPaymentInputPort;
    @Mock
    private CancelPaymentInputPort cancelPaymentInputPort;
    @Mock
    private PaymentDtoMapper paymentDtoMapper;
    @Mock
    private OrderQueryPort orderQueryPort;
    @Mock
    private MerchantQueryPort merchantQueryPort;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        PaymentController controller = new PaymentController(
                initiatePaymentInputPort,
                refundPaymentInputPort,
                getPaymentForUserInputPort,
                listPaymentsByOrderInputPort,
                listAdminPaymentsInputPort,
                syncPaymentInputPort,
                cancelPaymentInputPort,
                paymentDtoMapper,
                orderQueryPort,
                merchantQueryPort
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new PaymentExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(
                        JacksonMapperFactory.create()))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "user-123", "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static PaymentResult sampleResult(String paymentId, String status) {
        Instant now = Instant.now();
        return new PaymentResult(
                paymentId, "order-1", "user-123", null,
                new BigDecimal("100.00"), BigDecimal.ZERO, "VND",
                "STRIPE", status, "txn-1", null, null, null,
                now, now, now, null);
    }

    private static PaymentResponse sampleResponse(String paymentId, String status) {
        Instant now = Instant.now();
        return new PaymentResponse(
                paymentId, "order-1", "user-123", null,
                new BigDecimal("100.00"), BigDecimal.ZERO, "VND",
                "STRIPE", status, "txn-1", null, null, null,
                now, now, now, null, null);
    }

    @Test
    void initiateCreatesPayment() throws Exception {
        PaymentResult result = sampleResult("pay-1", "INITIATED");
        PaymentResponse response = sampleResponse("pay-1", "INITIATED");
        InitiatePaymentCommand command = new InitiatePaymentCommand(
                "order-1", "user-123", null,
                PaymentGatewayKind.STRIPE, "idem-1");
        
        Mockito.lenient().when(paymentDtoMapper.toCommand(
                any(InitiatePaymentRequest.class),
                any(String.class), any(String.class))).thenReturn(command);
        when(initiatePaymentInputPort.execute(any(InitiatePaymentCommand.class))).thenReturn(result);
        when(paymentDtoMapper.toResponse(result)).thenReturn(response);
 
        mockMvc.perform(post("/api/v1/payments")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "order-1",
                                  "gateway": "STRIPE",
                                  "idempotencyKey": "idem-1"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentId").value("pay-1"))
                .andExpect(jsonPath("$.data.status").value("INITIATED"));

        verify(initiatePaymentInputPort).execute(any(InitiatePaymentCommand.class));
    }

    @Test
    void initiateRejectsBlankOrderId() throws Exception {
        mockMvc.perform(post("/api/v1/payments")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "",
                                  "gateway": "STRIPE",
                                  "idempotencyKey": "idem-1"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.errorCode").value("VALIDATION_FAILED"));
    }

    @Test
    void initiateMissingMethodReturnsNotFound() throws Exception {
        InitiatePaymentCommand command = new InitiatePaymentCommand(
                "order-1", "user-123", "missing",
                PaymentGatewayKind.STRIPE, "idem-9");
        Mockito.lenient().when(paymentDtoMapper.toCommand(
                any(InitiatePaymentRequest.class),
                any(String.class), any(String.class))).thenReturn(command);
        
        when(initiatePaymentInputPort.execute(any(InitiatePaymentCommand.class)))
                .thenThrow(new PaymentException(PaymentErrorCode.METHOD_NOT_FOUND));

        mockMvc.perform(post("/api/v1/payments")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "order-1",
                                  "paymentMethodId": "missing",
                                  "gateway": "STRIPE",
                                  "idempotencyKey": "idem-9"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.data.errorCode").value(PaymentErrorCode.METHOD_NOT_FOUND.getCode()));
    }

    @Test
    void refundReturnsRefundedPayment() throws Exception {
        PaymentResult result = sampleResult("pay-2", "REFUNDED");
        PaymentResponse response = sampleResponse("pay-2", "REFUNDED");
        RefundPaymentCommand command = new RefundPaymentCommand(
                "pay-2", new BigDecimal("100.00"), "VND", "duplicate", "refund-key-1");
        Mockito.lenient().when(paymentDtoMapper.toCommand(
                any(String.class), any(RefundRequest.class), any(String.class))).thenReturn(command);

        when(refundPaymentInputPort.execute(any(RefundPaymentCommand.class))).thenReturn(result);
        when(paymentDtoMapper.toResponse(result)).thenReturn(response);

        mockMvc.perform(post("/api/v1/payments/pay-2/refund")
                        .header("Idempotency-Key", "refund-key-1")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 100.00,
                                  "currency": "VND",
                                  "reason": "duplicate"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentId").value("pay-2"))
                .andExpect(jsonPath("$.data.status").value("REFUNDED"));

        verify(refundPaymentInputPort).execute(any(RefundPaymentCommand.class));
    }

    @Test
    void syncReturnsUpdatedPayment() throws Exception {
        PaymentResult result = sampleResult("pay-7", "PAID");
        PaymentResponse response = sampleResponse("pay-7", "PAID");
        when(syncPaymentInputPort.execute("pay-7", "user-123")).thenReturn(result);
        when(paymentDtoMapper.toResponse(result)).thenReturn(response);

        mockMvc.perform(post("/api/v1/payments/pay-7/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentId").value("pay-7"))
                .andExpect(jsonPath("$.data.status").value("PAID"));

        verify(syncPaymentInputPort).execute("pay-7", "user-123");
    }

    @Test
    void cancelWithoutBodyReturnsCancelledPayment() throws Exception {
        PaymentResult result = sampleResult("pay-8", "CANCELLED");
        PaymentResponse response = sampleResponse("pay-8", "CANCELLED");
        when(cancelPaymentInputPort.execute("pay-8", "user-123", null)).thenReturn(result);
        when(paymentDtoMapper.toResponse(result)).thenReturn(response);

        mockMvc.perform(post("/api/v1/payments/pay-8/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        verify(cancelPaymentInputPort).execute("pay-8", "user-123", null);
    }

    @Test
    void cancelWithReasonPassesReasonToPort() throws Exception {
        PaymentResult result = sampleResult("pay-9", "CANCELLED");
        PaymentResponse response = sampleResponse("pay-9", "CANCELLED");
        when(cancelPaymentInputPort.execute("pay-9", "user-123", "changed mind")).thenReturn(result);
        when(paymentDtoMapper.toResponse(result)).thenReturn(response);

        mockMvc.perform(post("/api/v1/payments/pay-9/cancel")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "reason": "changed mind"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentId").value("pay-9"));

        verify(cancelPaymentInputPort).execute("pay-9", "user-123", "changed mind");
    }

    @Test
    void getReturnsPaymentForCurrentUser() throws Exception {
        PaymentResult result = sampleResult("pay-3", "PAID");
        PaymentResponse response = sampleResponse("pay-3", "PAID");
        when(getPaymentForUserInputPort.execute("pay-3", "user-123")).thenReturn(result);
        when(paymentDtoMapper.toResponse(result)).thenReturn(response);

        mockMvc.perform(get("/api/v1/payments/pay-3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentId").value("pay-3"))
                .andExpect(jsonPath("$.data.status").value("PAID"));

        verify(getPaymentForUserInputPort).execute("pay-3", "user-123");
    }

    @Test
    void listByOrderReturnsPayments() throws Exception {
        PaymentResult result = sampleResult("pay-4", "PAID");
        PaymentResponse response = sampleResponse("pay-4", "PAID");
        when(orderQueryPort.findOrderSummary("order-9"))
                .thenReturn(Optional.of(new OrderQueryPort.OrderSummary(
                        "order-9", "user-123", "merchant-1",
                        new BigDecimal("100.00"), "VND", "COMPLETED")));
        when(merchantQueryPort.findMerchantIdByOwnerId("user-123"))
                .thenReturn(Optional.of("merchant-1"));
        when(listPaymentsByOrderInputPort.execute("order-9")).thenReturn(List.of(result));
        when(paymentDtoMapper.toResponses(List.of(result))).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/payments/by-order/order-9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].paymentId").value("pay-4"));

        verify(listPaymentsByOrderInputPort).execute("order-9");
    }

    @Test
    void adminCanListPaymentsWithFiltersAndPaging() throws Exception {
        PaymentResult result = sampleResult("pay-admin", "PAID");
        PaymentResponse response = sampleResponse("pay-admin", "PAID");
        when(listAdminPaymentsInputPort.execute(any()))
                .thenReturn(new PageResult<>(List.of(result), 0, 20, 1));
        when(paymentDtoMapper.toResponses(List.of(result))).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/payments/admin")
                        .param("status", "PAID")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].paymentId").value("pay-admin"))
                .andExpect(jsonPath("$.paging.totalElements").value(1));
    }

    @Test
    void merchantCanListPaymentsForOwnOrder() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "merchant-owner", "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_MERCHANT"))));
        PaymentResult result = sampleResult("pay-5", "PAID");
        PaymentResponse response = sampleResponse("pay-5", "PAID");
        when(orderQueryPort.findOrderSummary("order-9"))
                .thenReturn(Optional.of(new OrderQueryPort.OrderSummary(
                        "order-9", "buyer-1", "merchant-1",
                        new BigDecimal("100.00"), "VND", "COMPLETED")));
        when(merchantQueryPort.findMerchantIdByOwnerId("merchant-owner"))
                .thenReturn(Optional.of("merchant-1"));
        when(listPaymentsByOrderInputPort.execute("order-9")).thenReturn(List.of(result));
        when(paymentDtoMapper.toResponses(List.of(result))).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/payments/by-order/order-9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].paymentId").value("pay-5"));
    }

    @Test
    void merchantCannotListPaymentsForOtherMerchantOrder() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "merchant-owner", "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_MERCHANT"))));
        when(orderQueryPort.findOrderSummary("order-9"))
                .thenReturn(Optional.of(new OrderQueryPort.OrderSummary(
                        "order-9", "buyer-1", "merchant-2",
                        new BigDecimal("100.00"), "VND", "COMPLETED")));
        when(merchantQueryPort.findMerchantIdByOwnerId("merchant-owner"))
                .thenReturn(Optional.of("merchant-1"));

        mockMvc.perform(get("/api/v1/payments/by-order/order-9"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data.errorCode").value("PAY_009"));

        verify(listPaymentsByOrderInputPort, never()).execute(any());
    }

    @Test
    void adminCanListPaymentsForAnyOrder() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "admin-1", "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_SYSTEM_ADMIN"))));
        PaymentResult result = sampleResult("pay-6", "PAID");
        PaymentResponse response = sampleResponse("pay-6", "PAID");
        when(orderQueryPort.findOrderSummary("order-9"))
                .thenReturn(Optional.of(new OrderQueryPort.OrderSummary(
                        "order-9", "buyer-1", "merchant-2",
                        new BigDecimal("100.00"), "VND", "COMPLETED")));
        when(listPaymentsByOrderInputPort.execute("order-9")).thenReturn(List.of(result));
        when(paymentDtoMapper.toResponses(List.of(result))).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/payments/by-order/order-9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].paymentId").value("pay-6"));

        verify(merchantQueryPort, never()).findMerchantIdByOwnerId(any());
    }
}
