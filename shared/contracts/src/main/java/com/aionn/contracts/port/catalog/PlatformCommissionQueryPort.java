package com.aionn.contracts.port.catalog;

import java.math.BigDecimal;

/**
 * Supplies the single platform-wide commission rate. Every merchant uses this
 * rate at settlement time; historical settlements keep their own commission
 * amount in the ledger.
 */
public interface PlatformCommissionQueryPort {

    BigDecimal getPlatformCommissionRate();
}
