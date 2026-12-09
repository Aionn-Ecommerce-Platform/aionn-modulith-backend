package com.aionn.payment.application.usecase.payout;

import com.aionn.payment.application.dto.payout.command.ReconcileCodCommand;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;
import com.aionn.payment.application.mapper.CodReconciliationResultMapper;
import com.aionn.payment.application.port.in.payout.ReconcileCodInputPort;
import com.aionn.payment.application.service.CodReconciliationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReconcileCodUseCase implements ReconcileCodInputPort {

    private final CodReconciliationService codReconciliationService;
    private final CodReconciliationResultMapper codReconciliationResultMapper;

    @Override
    @Transactional
    public CodReconciliationResult execute(ReconcileCodCommand command) {
        return codReconciliationResultMapper.toResult(codReconciliationService.reconcile(
                command.codId(), command.collectedAmount(), command.carrierFee(),
                command.remittanceRef(), command.note()));
    }
}
