package com.aionn.payment.application.usecase.payout;

import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;
import com.aionn.payment.application.mapper.CodReconciliationResultMapper;
import com.aionn.payment.application.port.in.payout.ListCodReconciliationsQueryPort;
import com.aionn.payment.application.service.CodReconciliationService;
import com.aionn.payment.domain.model.CodReconciliation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListCodReconciliationsUseCase implements ListCodReconciliationsQueryPort {

    private final CodReconciliationService codReconciliationService;
    private final CodReconciliationResultMapper codReconciliationResultMapper;

    @Override
    @Transactional(readOnly = true)
    public PageResult<CodReconciliationResult> execute(String status, String search, int page, int size) {
        PageResult<CodReconciliation> result =
                codReconciliationService.listPaged(status, search, page, size);
        return new PageResult<>(
                codReconciliationResultMapper.toResults(result.content()),
                result.page(), result.size(), result.totalElements());
    }
}
