package com.aionn.inventory.application.service;

import com.aionn.inventory.application.dto.inventory.command.AuditInventoryCommand;
import com.aionn.inventory.application.dto.inventory.command.ConfigureSafetyStockCommand;
import com.aionn.inventory.application.dto.inventory.command.EmergencyLockCommand;
import com.aionn.inventory.application.dto.inventory.command.EmergencyUnlockCommand;
import com.aionn.inventory.application.dto.inventory.command.InitializeStockCommand;
import com.aionn.inventory.application.dto.inventory.command.ManualAdjustmentCommand;
import com.aionn.inventory.application.dto.inventory.command.TrackBatchAndExpiryCommand;
import com.aionn.inventory.application.port.out.InventoryItemPersistencePort;
import com.aionn.inventory.application.port.out.StockAdjustmentPersistencePort;
import com.aionn.inventory.application.port.out.WarehousePersistencePort;
import com.aionn.inventory.domain.exception.InventoryErrorCode;
import com.aionn.inventory.domain.exception.InventoryException;
import com.aionn.inventory.domain.model.InventoryItem;
import com.aionn.inventory.domain.model.StockAdjustment;
import com.aionn.inventory.domain.model.Warehouse;
import com.aionn.inventory.domain.valueobject.AdjustmentType;
import com.aionn.inventory.domain.valueobject.InventoryItemKey;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class InventoryItemService {

    private final InventoryItemPersistencePort inventoryItemPersistencePort;
    private final WarehousePersistencePort warehousePersistencePort;
    private final StockAdjustmentPersistencePort stockAdjustmentPersistencePort;
    private final EventPublisher eventPublisher;
    private final MerchantQueryPort merchantQueryPort;
    private final Clock clock;

    public InventoryItem initialize(InitializeStockCommand command) {
        OwnerContext ctx = ownerContext(command.ownerId(), command.warehouseId());
        if (!ctx.warehouse().getStatus().canFulfill()) {
            throw new InventoryException(InventoryErrorCode.WAREHOUSE_INVALID_TRANSITION,
                    "Cannot initialize stock for a non-active warehouse");
        }
        InventoryItemKey key = new InventoryItemKey(command.skuId(), command.warehouseId());
        if (inventoryItemPersistencePort.findByKey(key).isPresent()) {
            throw new InventoryException(InventoryErrorCode.INVENTORY_ALREADY_INITIALIZED);
        }
        InventoryItem item = InventoryItem.initialize(key, command.initialQty(), clock);
        InventoryItem saved;
        try {
            saved = inventoryItemPersistencePort.save(item);
        } catch (DataIntegrityViolationException ex) {
            throw new InventoryException(InventoryErrorCode.INVENTORY_ALREADY_INITIALIZED);
        }
        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    public InventoryItem configureSafetyStock(ConfigureSafetyStockCommand command) {
        ownerContext(command.ownerId(), command.warehouseId());
        InventoryItem item = lockedItem(command.skuId(), command.warehouseId());
        item.configureSafetyStock(command.safetyStockQty(), clock);
        InventoryItem saved = inventoryItemPersistencePort.save(item);
        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    public InventoryItem trackBatchAndExpiry(TrackBatchAndExpiryCommand command) {
        ownerContext(command.ownerId(), command.warehouseId());
        InventoryItem item = lockedItem(command.skuId(), command.warehouseId());
        item.trackBatchAndExpiry(command.batchNo(), command.expiryDate(), clock);
        InventoryItem saved = inventoryItemPersistencePort.save(item);
        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    public InventoryItem manualAdjustment(ManualAdjustmentCommand command) {
        ownerContext(command.ownerId(), command.warehouseId());
        InventoryItem item = lockedItem(command.skuId(), command.warehouseId());

        int signedDelta = switch (command.type()) {
            case MANUAL_INCREASE, TRANSFER_IN -> Math.abs(command.qty());
            case MANUAL_DECREASE, DAMAGED, TRANSFER_OUT -> -Math.abs(command.qty());
            case OUTBOUND -> throw new InventoryException(InventoryErrorCode.STOCK_ADJUSTMENT_INVALID,
                    "Use commit reservation for OUTBOUND");
        };
        item.adjust(signedDelta, command.type(), command.reason(), clock);
        item.emitBreachIfApplicable(clock);
        InventoryItem saved = inventoryItemPersistencePort.save(item);

        StockAdjustment adjustment = StockAdjustment.manual(IdGenerator.ulid(),
                command.skuId(), command.warehouseId(), Math.abs(signedDelta), command.type(), command.reason(), clock);
        stockAdjustmentPersistencePort.save(adjustment);
        eventPublisher.publish(adjustment.pullEvents());

        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    /**
     * Restock goods returned to a warehouse. The destination may not have a row
     * for the SKU yet, so create and lock it before increasing the quantity.
     */
    public InventoryItem restockReturned(String ownerId, String skuId, String warehouseId,
            int qty, String reason) {
        ownerContext(ownerId, warehouseId);
        InventoryItem item = inventoryItemPersistencePort.createIfAbsentAndLock(
                new InventoryItemKey(skuId, warehouseId), clock.instant());
        item.adjust(Math.abs(qty), AdjustmentType.MANUAL_INCREASE, reason, clock);
        item.emitBreachIfApplicable(clock);
        InventoryItem saved = inventoryItemPersistencePort.save(item);
        StockAdjustment adjustment = StockAdjustment.manual(IdGenerator.ulid(), skuId, warehouseId,
                Math.abs(qty), AdjustmentType.MANUAL_INCREASE, reason, clock);
        stockAdjustmentPersistencePort.save(adjustment);
        eventPublisher.publish(adjustment.pullEvents());
        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    public InventoryItem emergencyLock(EmergencyLockCommand command) {
        InventoryItem item = lockedItem(command.skuId(), command.warehouseId());
        item.emergencyLock(command.adminId(), command.reason(), clock);
        InventoryItem saved = inventoryItemPersistencePort.save(item);
        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    public InventoryItem emergencyUnlock(EmergencyUnlockCommand command) {
        InventoryItem item = lockedItem(command.skuId(), command.warehouseId());
        item.emergencyUnlock(command.adminId(), clock);
        InventoryItem saved = inventoryItemPersistencePort.save(item);
        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    public InventoryItem auditInventory(AuditInventoryCommand command) {
        ownerContext(command.ownerId(), command.warehouseId());
        InventoryItem item = lockedItem(command.skuId(), command.warehouseId());
        item.recordAudit(IdGenerator.ulid(), command.actualQty(), clock);
        item.emitBreachIfApplicable(clock);
        InventoryItem saved = inventoryItemPersistencePort.save(item);
        eventPublisher.publish(item.pullEvents());
        return saved;
    }

    @Transactional(readOnly = true)
    public InventoryItem get(String skuId, String warehouseId) {
        return inventoryItemPersistencePort.findByKey(new InventoryItemKey(skuId, warehouseId))
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.INVENTORY_ITEM_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public InventoryItem getForOwner(String ownerId, String skuId, String warehouseId) {
        ownerContext(ownerId, warehouseId);
        return inventoryItemPersistencePort.findByKey(new InventoryItemKey(skuId, warehouseId))
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.INVENTORY_ITEM_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public List<InventoryItem> listBySku(String skuId) {
        return inventoryItemPersistencePort.findBySku(skuId);
    }

    @Transactional(readOnly = true)
    public PageResult<InventoryItem> listByWarehouse(
            String ownerId, String warehouseId, String search, String stockStatus,
            OffsetPagination pagination) {
        Warehouse warehouse = warehousePersistencePort.findById(warehouseId)
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.WAREHOUSE_NOT_FOUND));
        String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.WAREHOUSE_FORBIDDEN,
                        "No merchant registered for the authenticated user"));
        warehouse.ensureOwnedBy(merchantId);
        return inventoryItemPersistencePort.findByWarehouse(
                warehouseId, search, stockStatus, pagination);
    }

    @Transactional(readOnly = true)
    public InventoryItemPersistencePort.WarehouseStats warehouseStats(
            String ownerId, String warehouseId) {
        ownerContext(ownerId, warehouseId);
        return inventoryItemPersistencePort.summarizeByWarehouse(warehouseId);
    }

    @Transactional(readOnly = true)
    public InventoryItemPersistencePort.WarehouseStats adminStats() {
        return inventoryItemPersistencePort.summarizeAll();
    }

    private OwnerContext ownerContext(String ownerId, String warehouseId) {
        String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.WAREHOUSE_FORBIDDEN,
                        "No merchant registered for the authenticated user"));
        Warehouse warehouse = warehousePersistencePort.findById(warehouseId)
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.WAREHOUSE_NOT_FOUND));
        warehouse.ensureOwnedBy(merchantId);
        return new OwnerContext(merchantId, warehouse);
    }

    private InventoryItem lockedItem(String skuId, String warehouseId) {
        return inventoryItemPersistencePort.lockByKey(new InventoryItemKey(skuId, warehouseId))
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.INVENTORY_ITEM_NOT_FOUND));
    }

    private record OwnerContext(String merchantId, Warehouse warehouse) {
    }
}
