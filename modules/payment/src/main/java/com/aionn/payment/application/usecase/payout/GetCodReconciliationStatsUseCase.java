package com.aionn.payment.application.usecase.payout;

import com.aionn.payment.application.dto.payout.result.CodReconciliationStatsResult;
import com.aionn.payment.application.port.in.payout.GetCodReconciliationStatsQueryPort;
import com.aionn.payment.application.service.CodReconciliationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetCodReconciliationStatsUseCase implements GetCodReconciliationStatsQueryPort {

    private final CodReconciliationService codReconciliationService;

    @Override
    @Transactional(readOnly = true)
    public CodReconciliationStatsResult execute() {
        return codReconciliationService.stats();
    }
}
