package com.aionn.inventory.application.service;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.warehouse.command.AdjustPriorityCommand;
import com.aionn.inventory.application.dto.warehouse.command.ChangeStatusCommand;
import com.aionn.inventory.application.dto.warehouse.command.CreateWarehouseCommand;
import com.aionn.inventory.application.dto.warehouse.command.LiftSuspensionCommand;
import com.aionn.inventory.application.dto.warehouse.command.SuspendWarehouseCommand;
import com.aionn.inventory.application.dto.warehouse.command.UpdateWarehouseAddressCommand;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseStatsResult;
import com.aionn.inventory.application.port.out.WarehousePersistencePort;
import com.aionn.inventory.domain.exception.InventoryErrorCode;
import com.aionn.inventory.domain.exception.InventoryException;
import com.aionn.inventory.domain.model.Warehouse;
import com.aionn.inventory.domain.valueobject.WarehouseStatus;
import com.aionn.contracts.port.shipping.WarehouseAddressValidationPort;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class WarehouseService {

    private final WarehousePersistencePort warehousePersistencePort;
    private final EventPublisher eventPublisher;
    private final WarehouseAddressValidationPort addressValidationPort;
    private final Clock clock;

    public Warehouse create(CreateWarehouseCommand command) {
        ensureResolvableAddress(command.provinceCode(), command.districtCode(), command.wardCode());
        Warehouse warehouse = Warehouse.create(IdGenerator.ulid(),
                command.merchantId(), command.address(),
                command.pickupName(), command.pickupPhone(),
                command.provinceCode(), command.districtCode(), command.wardCode(),
                command.priorityLevel(), clock);
        Warehouse saved = warehousePersistencePort.save(warehouse);
        eventPublisher.publish(warehouse.pullEvents());
        return saved;
    }

    public Warehouse updateAddress(UpdateWarehouseAddressCommand command) {
        Warehouse warehouse = ownedByOwner(command.warehouseId(), command.ownerId());
        ensureResolvableAddress(command.provinceCode(), command.districtCode(), command.wardCode());
        warehouse.updatePickupAddress(command.address(), command.pickupName(), command.pickupPhone(),
                command.provinceCode(), command.districtCode(), command.wardCode(), clock);
        Warehouse saved = warehousePersistencePort.save(warehouse);
        eventPublisher.publish(warehouse.pullEvents());
        return saved;
    }

    public Warehouse changeStatus(ChangeStatusCommand command) {
        Warehouse warehouse = ownedByOwner(command.warehouseId(), command.ownerId());
        WarehouseStatus next;
        try {
            next = WarehouseStatus.valueOf(command.status());
        } catch (IllegalArgumentException ex) {
            throw new InventoryException(InventoryErrorCode.INVALID_ARGUMENT,
                    "Unknown status: " + command.status());
        }
        warehouse.changeStatus(next, clock);
        Warehouse saved = warehousePersistencePort.save(warehouse);
        eventPublisher.publish(warehouse.pullEvents());
        return saved;
    }

    public Warehouse adjustPriority(AdjustPriorityCommand command) {
        Warehouse warehouse = ownedByOwner(command.warehouseId(), command.ownerId());
        warehouse.adjustPriority(command.priorityLevel(), clock);
        Warehouse saved = warehousePersistencePort.save(warehouse);
        eventPublisher.publish(warehouse.pullEvents());
        return saved;
    }

    public Warehouse suspend(SuspendWarehouseCommand command) {
        Warehouse warehouse = required(command.warehouseId());
        warehouse.suspend(command.adminId(), command.reason(), clock);
        Warehouse saved = warehousePersistencePort.save(warehouse);
        eventPublisher.publish(warehouse.pullEvents());
        return saved;
    }

    public Warehouse liftSuspension(LiftSuspensionCommand command) {
        Warehouse warehouse = required(command.warehouseId());
        warehouse.liftSuspension(clock);
        Warehouse saved = warehousePersistencePort.save(warehouse);
        eventPublisher.publish(warehouse.pullEvents());
        return saved;
    }

    @Transactional(readOnly = true)
    public Warehouse get(String warehouseId) {
        return required(warehouseId);
    }

    @Transactional(readOnly = true)
    public Warehouse getOwned(String warehouseId, String merchantId) {
        Warehouse warehouse = required(warehouseId);
        warehouse.ensureOwnedBy(merchantId);
        return warehouse;
    }

    @Transactional(readOnly = true)
    public List<Warehouse> listByOwner(String ownerId) {
        return warehousePersistencePort.findByMerchantOrderByPriority(ownerId);
    }

    @Transactional(readOnly = true)
    public PageResult<Warehouse> searchByOwner(
            String ownerId, String status, String search, OffsetPagination pagination) {
        return warehousePersistencePort.searchByMerchant(ownerId, status, search, pagination);
    }

    @Transactional(readOnly = true)
    public PageResult<Warehouse> searchAll(
            String status, String search, OffsetPagination pagination) {
        return warehousePersistencePort.searchAll(status, search, pagination);
    }

    @Transactional(readOnly = true)
    public WarehouseStatsResult statsByOwner(String ownerId) {
        return new WarehouseStatsResult(
                warehousePersistencePort.countByMerchant(ownerId),
                warehousePersistencePort.countByMerchantAndStatus(ownerId, WarehouseStatus.ACTIVE),
                warehousePersistencePort.countByMerchantAndStatus(ownerId, WarehouseStatus.INACTIVE),
                warehousePersistencePort.countByMerchantAndStatus(ownerId, WarehouseStatus.SUSPENDED));
    }

    private Warehouse required(String warehouseId) {
        return warehousePersistencePort.findById(warehouseId)
                .orElseThrow(() -> new InventoryException(InventoryErrorCode.WAREHOUSE_NOT_FOUND));
    }

    private void ensureResolvableAddress(String provinceCode, String districtCode, String wardCode) {
        if (isBlank(provinceCode) || isBlank(districtCode) || isBlank(wardCode)) {
            throw new InventoryException(InventoryErrorCode.INVALID_ARGUMENT,
                    "Pickup address requires province, district and ward codes");
        }
        addressValidationPort.validate(provinceCode, districtCode, wardCode)
                .ifPresent(message -> {
                    throw new InventoryException(InventoryErrorCode.INVALID_ARGUMENT, message);
                });
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    Warehouse ownedByOwner(String warehouseId, String ownerId) {
        Warehouse warehouse = required(warehouseId);
        warehouse.ensureOwnedBy(ownerId);
        return warehouse;
    }
}
