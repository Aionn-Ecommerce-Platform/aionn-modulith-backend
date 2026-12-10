package com.aionn.catalog.application.port.out.settings;

import java.math.BigDecimal;

public interface CatalogSettingsPort {
    BigDecimal getPlatformCommissionRate();
    void updatePlatformCommissionRate(BigDecimal rate);
}
