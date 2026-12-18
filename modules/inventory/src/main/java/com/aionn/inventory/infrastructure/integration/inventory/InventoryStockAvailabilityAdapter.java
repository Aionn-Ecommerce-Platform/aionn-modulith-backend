package com.aionn.inventory.infrastructure.integration.inventory;

import com.aionn.inventory.application.port.out.InventoryItemPersistencePort;
import com.aionn.contracts.port.inventory.StockAvailabilityQueryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Set;






@Component
@RequiredArgsConstructor
public class InventoryStockAvailabilityAdapter implements StockAvailabilityQueryPort {

    private final InventoryItemPersistencePort inventoryItemPersistencePort;

    @Override
    @Transactional(readOnly = true)
    public Set<String> filterAvailable(Collection<String> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return Set.of();
        }
        // One projection query for the whole set. A SKU counts as available when any warehouse can
        // ship it; which warehouse serves the order is decided later by the warehouse selector.
        return inventoryItemPersistencePort.findAvailableSkus(skuIds);
    }
}
