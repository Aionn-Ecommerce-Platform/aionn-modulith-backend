package com.aionn.promotion.application.usecase.voucher;

import com.aionn.promotion.application.dto.voucher.result.VoucherResult;
import com.aionn.promotion.application.mapper.VoucherResultMapper;
import com.aionn.promotion.application.port.in.voucher.SetShopVoucherActiveInputPort;
import com.aionn.promotion.application.service.ShopVoucherService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SetShopVoucherActiveUseCase implements SetShopVoucherActiveInputPort {

    private final ShopVoucherService shopVoucherService;
    private final VoucherResultMapper voucherResultMapper;

    @Override
    @Transactional
    public VoucherResult execute(String ownerId, String voucherCode, boolean active) {
        return voucherResultMapper.toResult(shopVoucherService.setActive(ownerId, voucherCode, active));
    }
}
