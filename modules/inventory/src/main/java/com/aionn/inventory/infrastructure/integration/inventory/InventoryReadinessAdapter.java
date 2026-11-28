package com.aionn.inventory.infrastructure.integration.inventory;

import com.aionn.contracts.port.inventory.InventoryReadinessPort;
import com.aionn.inventory.domain.valueobject.WarehouseStatus;
import com.aionn.inventory.infrastructure.persistence.repository.InventoryItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class InventoryReadinessAdapter implements InventoryReadinessPort {

    private final InventoryItemRepository inventoryItemRepository;

    @Override
    public Set<String> findSkusWithoutInventory(Collection<String> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return Set.of();
        }
        Set<String> existing = new HashSet<>(inventoryItemRepository.findSkuIdsWithInventory(
                skuIds, WarehouseStatus.ACTIVE.name()));
        return skuIds.stream()
                .filter(skuId -> !existing.contains(skuId))
                .collect(java.util.stream.Collectors.toSet());
    }
}
