package com.aionn.payment.application.port.in.payout;

import com.aionn.payment.application.dto.payout.result.MerchantPayoutResult;

public interface CancelPayoutInputPort {
    MerchantPayoutResult execute(String ownerId, String payoutId);
}
