package com.aionn.promotion.application.port.in.voucher;

import com.aionn.promotion.application.dto.voucher.result.VoucherResult;

import java.math.BigDecimal;
import java.util.List;

public interface ListMyShopVouchersInputPort {
    List<VoucherResult> execute(String ownerId, int limit);

    List<VoucherResult> search(String ownerId, String search, Boolean active,
            BigDecimal minDiscount, BigDecimal maxDiscount, int limit);
}
