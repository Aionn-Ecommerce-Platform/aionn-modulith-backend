package com.aionn.contracts.port.inventory;

import java.util.Collection;
import java.util.Set;






public interface InventoryReadinessPort {

    Set<String> findSkusWithoutInventory(Collection<String> skuIds);
}
