package com.aionn.payment.adapter.rest.mapper.payment;

import com.aionn.payment.adapter.rest.dto.payment.request.InitiatePaymentRequest;
import com.aionn.payment.adapter.rest.dto.payment.request.RefundRequest;
import com.aionn.payment.adapter.rest.dto.payment.response.PaymentResponse;
import com.aionn.payment.application.dto.payment.command.ConfirmPaymentCommand;
import com.aionn.payment.application.dto.payment.command.FailPaymentCommand;
import com.aionn.payment.application.dto.payment.command.InitiatePaymentCommand;
import com.aionn.payment.application.dto.payment.command.RefundPaymentCommand;
import com.aionn.payment.application.dto.payment.query.ListAdminPaymentsQuery;
import com.aionn.payment.application.dto.payment.result.PaymentResult;
import com.aionn.payment.application.port.out.PaymentProviderClient;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface PaymentDtoMapper {

    @Mapping(target = "paymentMethodToken", ignore = true)
    @Mapping(target = "returnUrl", ignore = true)
    InitiatePaymentCommand toCommand(InitiatePaymentRequest request, String userId, String idempotencyKey);

    @Mapping(target = "adminInitiated", constant = "true")
    RefundPaymentCommand toCommand(String paymentId, RefundRequest request, String idempotencyKey);

    default ConfirmPaymentCommand toConfirmCommand(PaymentProviderClient.WebhookEvent event) {
        return new ConfirmPaymentCommand(
                event.paymentId(), event.transactionNo(), event.amount(), event.currency());
    }

    default FailPaymentCommand toFailCommand(PaymentProviderClient.WebhookEvent event, String defaultErrorCode) {
        String errorCode = event.errorCode() != null ? event.errorCode() : defaultErrorCode;
        return new FailPaymentCommand(event.paymentId(), errorCode, event.errorReason());
    }

    default ListAdminPaymentsQuery toListAdminPaymentsQuery(String status, String gateway, String search,
            java.time.Instant from, java.time.Instant to, int page, int size) {
        return new ListAdminPaymentsQuery(status, gateway, search, from, to, page, size);
    }

    PaymentResponse toResponse(PaymentResult result);

    List<PaymentResponse> toResponses(List<PaymentResult> results);
}
