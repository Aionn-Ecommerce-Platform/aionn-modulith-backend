package com.aionn.catalog.infrastructure.integration.merchant;

import com.aionn.catalog.application.port.out.settings.CatalogSettingsPort;
import com.aionn.contracts.port.catalog.PlatformCommissionQueryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
@RequiredArgsConstructor
public class CatalogPlatformCommissionQueryAdapter implements PlatformCommissionQueryPort {

    private final CatalogSettingsPort catalogSettingsPort;

    @Override
    public BigDecimal getPlatformCommissionRate() {
        return catalogSettingsPort.getPlatformCommissionRate();
    }
}
