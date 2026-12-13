package com.aionn.inventory.domain.model;

import com.aionn.sharedkernel.domain.Guard;
import com.aionn.sharedkernel.domain.model.AggregateRoot;
import com.aionn.inventory.domain.event.WarehouseEvents;
import com.aionn.inventory.domain.exception.InventoryErrorCode;
import com.aionn.inventory.domain.exception.InventoryException;
import com.aionn.inventory.domain.valueobject.WarehouseStatus;
import lombok.Getter;

import java.time.Clock;
import java.time.Instant;

@Getter
public class Warehouse extends AggregateRoot {

    private final String warehouseId;
    private final String merchantId;
    private String address;
    private String pickupName;
    private String pickupPhone;
    private String provinceCode;
    private String districtCode;
    private String wardCode;
    private int priorityLevel;
    private WarehouseStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    public Warehouse(
            String warehouseId,
            String merchantId,
            String address,
            String pickupName,
            String pickupPhone,
            String provinceCode,
            String districtCode,
            String wardCode,
            int priorityLevel,
            WarehouseStatus status,
            Instant createdAt,
            Instant updatedAt) {
        this.warehouseId = warehouseId;
        this.merchantId = merchantId;
        this.address = address;
        this.pickupName = pickupName;
        this.pickupPhone = pickupPhone;
        this.provinceCode = provinceCode;
        this.districtCode = districtCode;
        this.wardCode = wardCode;
        this.priorityLevel = priorityLevel;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Warehouse create(String warehouseId, String merchantId, String address, int priorityLevel, Clock clock) {
        return create(warehouseId, merchantId, address, null, null, null, null, null, priorityLevel, clock);
    }

    public static Warehouse create(String warehouseId, String merchantId, String address,
            String pickupName, String pickupPhone, String provinceCode, String districtCode, String wardCode,
            int priorityLevel, Clock clock) {
        Guard.require(merchantId != null && !merchantId.isBlank(),
                () -> new InventoryException(InventoryErrorCode.INVALID_ARGUMENT, "merchantId must not be blank"));
        Guard.require(priorityLevel >= 0,
                () -> new InventoryException(InventoryErrorCode.INVALID_ARGUMENT, "priorityLevel must be >= 0"));
        Instant now = clock.instant();
        Warehouse warehouse = new Warehouse(warehouseId, merchantId, address,
                pickupName, pickupPhone, provinceCode, districtCode, wardCode,
                priorityLevel, WarehouseStatus.ACTIVE, now, now);
        warehouse.registerEvent(new WarehouseEvents.WarehouseCreated(
                warehouseId, merchantId, address, WarehouseStatus.ACTIVE.name(), now));
        return warehouse;
    }

    public boolean hasPickupAddress() {
        return pickupName != null && !pickupName.isBlank()
                && pickupPhone != null && !pickupPhone.isBlank()
                && provinceCode != null && !provinceCode.isBlank()
                && districtCode != null && !districtCode.isBlank()
                && wardCode != null && !wardCode.isBlank();
    }

    public void ensureOwnedBy(String merchantId) {
        Guard.require(this.merchantId.equals(merchantId),
                () -> new InventoryException(InventoryErrorCode.WAREHOUSE_FORBIDDEN));
    }

    public void changeStatus(WarehouseStatus next, Clock clock) {
        Guard.require(status != WarehouseStatus.SUSPENDED,
                () -> new InventoryException(InventoryErrorCode.WAREHOUSE_INVALID_TRANSITION,
                        "Suspended warehouses can only be reactivated by an admin via liftSuspension"));
        Guard.require(next != WarehouseStatus.SUSPENDED,
                () -> new InventoryException(InventoryErrorCode.WAREHOUSE_INVALID_TRANSITION,
                        "Use suspend(adminId, reason) for SUSPENDED"));
        Guard.require(status.canTransitionTo(next),
                () -> new InventoryException(InventoryErrorCode.WAREHOUSE_INVALID_TRANSITION,
                        "Cannot transition warehouse from " + status + " to " + next));
        this.status = next;
        touch(clock);
        registerEvent(new WarehouseEvents.WarehouseStatusChanged(warehouseId, next.name(), updatedAt));
    }

    public void adjustPriority(int newPriority, Clock clock) {
        Guard.require(newPriority >= 0,
                () -> new InventoryException(InventoryErrorCode.INVALID_ARGUMENT, "priorityLevel must be >= 0"));
        this.priorityLevel = newPriority;
        touch(clock);
        registerEvent(new WarehouseEvents.WarehousePriorityAdjusted(warehouseId, merchantId, newPriority, updatedAt,
                updatedAt));
    }

    public void updatePickupAddress(String address, String pickupName, String pickupPhone,
            String provinceCode, String districtCode, String wardCode, Clock clock) {
        requireText(address, "address");
        requireText(pickupName, "pickupName");
        requireText(pickupPhone, "pickupPhone");
        requireText(provinceCode, "provinceCode");
        requireText(districtCode, "districtCode");
        requireText(wardCode, "wardCode");
        this.address = address.trim();
        this.pickupName = pickupName.trim();
        this.pickupPhone = pickupPhone.trim();
        this.provinceCode = provinceCode.trim();
        this.districtCode = districtCode.trim();
        this.wardCode = wardCode.trim();
        touch(clock);
        registerEvent(new WarehouseEvents.WarehousePickupAddressUpdated(
                warehouseId, merchantId, updatedAt));
    }

    private static void requireText(String value, String field) {
        Guard.require(value != null && !value.isBlank(),
                () -> new InventoryException(InventoryErrorCode.INVALID_ARGUMENT,
                        field + " must not be blank"));
    }

    public void suspend(String adminId, String reason, Clock clock) {
        Guard.require(status.canTransitionTo(WarehouseStatus.SUSPENDED),
                () -> new InventoryException(InventoryErrorCode.WAREHOUSE_INVALID_TRANSITION,
                        "Cannot suspend a " + status + " warehouse"));
        this.status = WarehouseStatus.SUSPENDED;
        touch(clock);
        registerEvent(new WarehouseEvents.WarehouseSuspended(warehouseId, adminId, reason, updatedAt, updatedAt));
    }

    public void liftSuspension(Clock clock) {
        Guard.require(status == WarehouseStatus.SUSPENDED,
                () -> new InventoryException(InventoryErrorCode.WAREHOUSE_INVALID_TRANSITION,
                        "Warehouse is not suspended"));
        this.status = WarehouseStatus.ACTIVE;
        touch(clock);
        registerEvent(new WarehouseEvents.WarehouseStatusChanged(warehouseId, status.name(), updatedAt));
    }

    private void touch(Clock clock) {
        this.updatedAt = clock.instant();
    }

    @Override
    protected String aggregateId() {
        return warehouseId;
    }
}
