package com.aionn.payment.application.usecase.payout;

import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payout.result.MerchantPayoutResult;
import com.aionn.payment.application.mapper.PayoutResultMapper;
import com.aionn.payment.application.port.in.payout.ListPayoutsByStatusInputPort;
import com.aionn.payment.application.service.PayoutService;
import com.aionn.payment.domain.valueobject.PayoutStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListPayoutsByStatusUseCase implements ListPayoutsByStatusInputPort {

    private final PayoutService payoutService;
    private final PayoutResultMapper payoutResultMapper;

    @Override
    @Transactional(readOnly = true)
    public List<MerchantPayoutResult> execute(String status, int limit) {
        return payoutService.listByStatus(PayoutStatus.valueOf(status), limit).stream()
                .map(payoutResultMapper::toResult)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<MerchantPayoutResult> executePaged(String status, int page, int size) {
        return executePaged(status, null, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<MerchantPayoutResult> executePaged(String status, String search, int page, int size) {
        PageResult<com.aionn.payment.domain.model.MerchantPayout> result =
                payoutService.listByStatus(parseStatus(status), search, page, size);
        return new PageResult<>(
                result.content().stream().map(payoutResultMapper::toResult).toList(),
                result.page(), result.size(), result.totalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public com.aionn.payment.application.dto.payout.result.PayoutStatsResult stats() {
        return payoutService.stats();
    }

    private static PayoutStatus parseStatus(String status) {
        return status == null || status.isBlank()
                ? null
                : PayoutStatus.valueOf(status.trim().toUpperCase());
    }
}
