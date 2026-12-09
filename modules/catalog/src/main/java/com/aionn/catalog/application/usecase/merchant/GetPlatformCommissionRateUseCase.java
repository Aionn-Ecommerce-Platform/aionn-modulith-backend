package com.aionn.catalog.application.usecase.merchant;

import com.aionn.catalog.application.port.in.merchant.GetPlatformCommissionRateInputPort;
import com.aionn.catalog.application.port.out.settings.CatalogSettingsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetPlatformCommissionRateUseCase implements GetPlatformCommissionRateInputPort {

    private final CatalogSettingsPort catalogSettingsPort;

    @Override
    public BigDecimal execute() {
        return catalogSettingsPort.getPlatformCommissionRate();
    }
}
