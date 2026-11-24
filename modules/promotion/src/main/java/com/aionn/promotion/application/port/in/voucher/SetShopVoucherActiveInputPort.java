package com.aionn.promotion.application.port.in.voucher;

import com.aionn.promotion.application.dto.voucher.result.VoucherResult;

public interface SetShopVoucherActiveInputPort {
    VoucherResult execute(String ownerId, String voucherCode, boolean active);
}
