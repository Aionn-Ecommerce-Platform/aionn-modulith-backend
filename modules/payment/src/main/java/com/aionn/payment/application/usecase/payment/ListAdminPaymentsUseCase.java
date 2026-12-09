package com.aionn.payment.application.usecase.payment;

import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payment.query.ListAdminPaymentsQuery;
import com.aionn.payment.application.dto.payment.result.PaymentResult;
import com.aionn.payment.application.mapper.PaymentResultMapper;
import com.aionn.payment.application.port.in.payment.ListAdminPaymentsInputPort;
import com.aionn.payment.application.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListAdminPaymentsUseCase implements ListAdminPaymentsInputPort {

    private final PaymentService paymentService;
    private final PaymentResultMapper paymentResultMapper;

    @Override
    @Transactional(readOnly = true)
    public PageResult<PaymentResult> execute(ListAdminPaymentsQuery query) {
        PaymentService.AdminPaymentPage page = paymentService.listAdmin(
                query.status(), query.gateway(), query.search(),
                query.from(), query.to(), query.page(), query.size());
        return new PageResult<>(
                page.content().stream()
                        .map(payment -> paymentResultMapper.toResult(payment)
                                .withRefundEligible(paymentService.isRefundEligible(payment)))
                        .toList(),
                page.page(), page.size(), page.totalElements());
    }
}
