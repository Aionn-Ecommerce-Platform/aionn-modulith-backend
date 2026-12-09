package com.aionn.payment.application.dto.payout.command;

import com.aionn.sharedkernel.application.command.Command;

import java.math.BigDecimal;

public record ReconcileCodCommand(
        String codId,
        BigDecimal collectedAmount,
        BigDecimal carrierFee,
        String remittanceRef,
        String note) implements Command {
}
