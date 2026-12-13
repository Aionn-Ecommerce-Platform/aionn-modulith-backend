package com.aionn.payment.adapter.rest.controller;

import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.payment.adapter.rest.dto.payment.request.InitiatePaymentRequest;
import com.aionn.payment.adapter.rest.dto.payment.request.CancelPaymentRequest;
import com.aionn.payment.adapter.rest.dto.payment.request.RefundRequest;
import com.aionn.payment.adapter.rest.dto.payment.response.PaymentResponse;
import com.aionn.payment.adapter.rest.mapper.payment.PaymentDtoMapper;
import com.aionn.payment.adapter.rest.support.session.CurrentUserId;
import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payment.command.InitiatePaymentCommand;
import com.aionn.payment.application.dto.payment.command.RefundPaymentCommand;
import com.aionn.payment.application.dto.payment.result.PaymentResult;
import com.aionn.payment.application.port.in.payment.GetPaymentForUserInputPort;
import com.aionn.payment.application.port.in.payment.InitiatePaymentInputPort;
import com.aionn.payment.application.port.in.payment.ListAdminPaymentsInputPort;
import com.aionn.payment.application.port.in.payment.ListPaymentsByOrderInputPort;
import com.aionn.payment.application.port.in.payment.RefundPaymentInputPort;
import com.aionn.payment.application.port.in.payment.SyncPaymentInputPort;
import com.aionn.payment.application.port.in.payment.CancelPaymentInputPort;
import com.aionn.payment.domain.exception.PaymentErrorCode;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.response.PageMetadata;
import com.aionn.platform.web.support.idempotency.IdempotentRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@Tag(name = "Payment - Payment", description = "Payment lifecycle endpoints")
public class PaymentController {

    private final InitiatePaymentInputPort initiatePaymentInputPort;
    private final RefundPaymentInputPort refundPaymentInputPort;
    private final GetPaymentForUserInputPort getPaymentForUserInputPort;
    private final ListPaymentsByOrderInputPort listPaymentsByOrderInputPort;
    private final ListAdminPaymentsInputPort listAdminPaymentsInputPort;
    private final SyncPaymentInputPort syncPaymentInputPort;
    private final CancelPaymentInputPort cancelPaymentInputPort;
    private final PaymentDtoMapper paymentDtoMapper;
    private final OrderQueryPort orderQueryPort;
    private final MerchantQueryPort merchantQueryPort;

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Initiate payment")
    public ResponseEntity<ApiResponse<PaymentResponse>> initiate(
            @CurrentUserId String userId,
            @Valid @RequestBody InitiatePaymentRequest request) {
        InitiatePaymentCommand command = paymentDtoMapper.toCommand(request, userId, request.idempotencyKey());
        return ApiResponse.createdResponse("Payment initiated",
                paymentDtoMapper.toResponse(initiatePaymentInputPort.execute(command)));
    }

    @PostMapping("/{paymentId}/sync")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Sync payment status with the gateway")
    public ResponseEntity<ApiResponse<PaymentResponse>> sync(
            @CurrentUserId String userId,
            @PathVariable String paymentId) {
        return ResponseEntity.ok(ApiResponse.success(
                paymentDtoMapper.toResponse(syncPaymentInputPort.execute(paymentId, userId)),
                "Payment status synced"));
    }

    @PostMapping("/{paymentId}/cancel")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Cancel an uncompleted payment")
    public ResponseEntity<ApiResponse<PaymentResponse>> cancel(
            @CurrentUserId String userId,
            @PathVariable String paymentId,
            @RequestBody(required = false) @Valid CancelPaymentRequest request) {
        String reason = request == null ? null : request.reason();
        return ResponseEntity.ok(ApiResponse.success(
                paymentDtoMapper.toResponse(cancelPaymentInputPort.execute(paymentId, userId, reason)),
                "Payment cancelled"));
    }

    @PostMapping("/{paymentId}/refund")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @IdempotentRequest(ttlSeconds = 300)
    @Operation(summary = "Refund payment")
    public ResponseEntity<ApiResponse<PaymentResponse>> refund(
            @PathVariable String paymentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody RefundRequest request) {
        RefundPaymentCommand command = paymentDtoMapper.toCommand(paymentId, request, idempotencyKey);
        return ResponseEntity.ok(ApiResponse.success(
                paymentDtoMapper.toResponse(refundPaymentInputPort.execute(command)), "Payment refunded"));
    }

    @GetMapping("/admin")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "List payments for administrators")
    public ResponseEntity<ApiResponse<List<PaymentResponse>>> listAdmin(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String gateway,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageResult<PaymentResult> result = listAdminPaymentsInputPort.execute(
                paymentDtoMapper.toListAdminPaymentsQuery(status, gateway, search, from, to, page, size));
        return ResponseEntity.ok(ApiResponse.successWithPaging(
                paymentDtoMapper.toResponses(result.content()),
                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                "Payments fetched"));
    }

    @GetMapping("/{paymentId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get payment")
    public ResponseEntity<ApiResponse<PaymentResponse>> get(
            @CurrentUserId String userId,
            @PathVariable String paymentId) {
        return ResponseEntity.ok(ApiResponse.success(
                paymentDtoMapper.toResponse(getPaymentForUserInputPort.execute(paymentId, userId)),
                "Payment fetched"));
    }

    @GetMapping("/by-order/{orderId}")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN','ROLE_MERCHANT')")
    @Operation(summary = "List payments by order")
    public ResponseEntity<ApiResponse<List<PaymentResponse>>> listByOrder(
            @CurrentUserId String userId,
            @PathVariable String orderId) {
        OrderQueryPort.OrderSummary order = orderQueryPort.findOrderSummary(orderId)
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
        if (!isAdmin()) {
            String merchantId = merchantQueryPort.findMerchantIdByOwnerId(userId).orElse(null);
            if (merchantId == null || !merchantId.equals(order.merchantId())) {
                throw new PaymentException(PaymentErrorCode.PAYMENT_FORBIDDEN);
            }
        }
        return ResponseEntity.ok(ApiResponse.success(
                paymentDtoMapper.toResponses(listPaymentsByOrderInputPort.execute(orderId)),
                "Payments fetched"));
    }

    private boolean isAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority -> "ROLE_SYSTEM_ADMIN".equals(authority) || "ROLE_CS_ADMIN".equals(authority));
    }
}
