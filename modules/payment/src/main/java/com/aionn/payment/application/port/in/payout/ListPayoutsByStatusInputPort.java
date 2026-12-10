package com.aionn.payment.application.port.in.payout;

import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payout.result.MerchantPayoutResult;

import java.util.List;

public interface ListPayoutsByStatusInputPort {
    List<MerchantPayoutResult> execute(String status, int limit);

    PageResult<MerchantPayoutResult> executePaged(String status, int page, int size);

    PageResult<MerchantPayoutResult> executePaged(String status, String search, int page, int size);

    com.aionn.payment.application.dto.payout.result.PayoutStatsResult stats();
}
