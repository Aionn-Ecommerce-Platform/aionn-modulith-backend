package com.aionn.payment.application.port.in.payout;

import com.aionn.payment.application.dto.payout.result.CodReconciliationStatsResult;

public interface GetCodReconciliationStatsQueryPort {

    CodReconciliationStatsResult execute();
}
