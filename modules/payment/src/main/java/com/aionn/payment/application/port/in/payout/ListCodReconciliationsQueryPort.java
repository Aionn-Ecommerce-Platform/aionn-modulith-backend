package com.aionn.payment.application.port.in.payout;

import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;

public interface ListCodReconciliationsQueryPort {

    PageResult<CodReconciliationResult> execute(String status, String search, int page, int size);
}
