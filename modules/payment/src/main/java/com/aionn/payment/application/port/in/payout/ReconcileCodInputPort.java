package com.aionn.payment.application.port.in.payout;

import com.aionn.payment.application.dto.payout.command.ReconcileCodCommand;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;

public interface ReconcileCodInputPort {

    CodReconciliationResult execute(ReconcileCodCommand command);
}
