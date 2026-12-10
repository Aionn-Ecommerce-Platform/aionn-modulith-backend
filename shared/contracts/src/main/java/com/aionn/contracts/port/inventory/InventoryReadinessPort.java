package com.aionn.contracts.port.inventory;

import java.util.Collection;
import java.util.Set;

/**
 * Read-only readiness check used by catalog before a product is submitted or
 * published: every variant (SKU) must have an inventory row in an active
 * warehouse.
 */
public interface InventoryReadinessPort {

    Set<String> findSkusWithoutInventory(Collection<String> skuIds);
}
