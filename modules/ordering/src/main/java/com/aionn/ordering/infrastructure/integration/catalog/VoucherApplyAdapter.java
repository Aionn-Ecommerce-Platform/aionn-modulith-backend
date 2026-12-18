package com.aionn.ordering.infrastructure.integration.catalog;

import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.contracts.port.promotion.VoucherApplyPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
@RequiredArgsConstructor
public class VoucherApplyAdapter implements VoucherGateway {

    private final VoucherApplyPort voucherApplyPort;

    @Override
    public Discount apply(String userId, String merchantId, String voucherCode, String orderId,
            BigDecimal lineSubtotal, String currency, List<String> orderCategoryIds) {
        VoucherApplyPort.Discount result = voucherApplyPort.apply(userId, merchantId, voucherCode,
                orderId, lineSubtotal, currency, orderCategoryIds);
        return new Discount(result.amount(), result.currency(), result.applied(), result.reason(),
                result.freeShipping());
    }

    @Override
    public Discount preview(String userId, String merchantId, String voucherCode, String orderId,
            BigDecimal lineSubtotal, String currency, List<String> orderCategoryIds) {
        VoucherApplyPort.Discount result = voucherApplyPort.preview(userId, merchantId, voucherCode,
                orderId, lineSubtotal, currency, orderCategoryIds);
        if (result == null) {
            return new Discount(BigDecimal.ZERO, currency, false, "voucher-not-found");
        }
        return new Discount(result.amount(), result.currency(), result.applied(), result.reason(),
                result.freeShipping());
    }

    @Override
    public VoucherInfo describe(String voucherCode) {
        VoucherApplyPort.VoucherInfo info = voucherApplyPort.describe(voucherCode);
        if (info == null) {
            return new VoucherInfo(false, null, false);
        }
        return new VoucherInfo(info.found(), info.merchantId(), info.freeShipping());
    }

    @Override
    public void release(String userId, String orderId, String reason) {
        voucherApplyPort.release(userId, orderId, reason);
    }
}
