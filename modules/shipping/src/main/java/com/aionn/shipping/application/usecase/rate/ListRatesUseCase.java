package com.aionn.shipping.application.usecase.rate;

import com.aionn.shipping.application.dto.common.PageResult;
import com.aionn.shipping.application.dto.rate.query.ListRatesQuery;
import com.aionn.shipping.application.dto.rate.result.ShippingRateResult;
import com.aionn.shipping.application.mapper.ShippingRateResultMapper;
import com.aionn.shipping.application.port.in.rate.ListRatesInputPort;
import com.aionn.shipping.application.service.ShippingRateService;
import com.aionn.shipping.domain.model.ShippingRate;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListRatesUseCase implements ListRatesInputPort {

    private final ShippingRateService rateService;
    private final ShippingRateResultMapper shippingRateResultMapper;

    @Override
    @Transactional(readOnly = true)
    public PageResult<ShippingRateResult> execute(ListRatesQuery query) {
        PageResult<ShippingRate> page = rateService.list(
                query.zoneCode(), OffsetPagination.of(query.page(), query.size()));
        return new PageResult<>(
                shippingRateResultMapper.toResults(page.content()),
                page.page(),
                page.size(),
                page.returned(),
                page.totalElements());
    }
}
