package com.aionn.shipping.application.port.in.rate;

import com.aionn.shipping.application.dto.common.PageResult;
import com.aionn.shipping.application.dto.rate.query.ListRatesQuery;
import com.aionn.shipping.application.dto.rate.result.ShippingRateResult;

public interface ListRatesInputPort {
    PageResult<ShippingRateResult> execute(ListRatesQuery query);
}
