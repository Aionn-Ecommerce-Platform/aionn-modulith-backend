package com.aionn.inventory.domain.valueobject;










public enum WarehouseStatus {
    ACTIVE,
    INACTIVE,
    SUSPENDED;

    public boolean canTransitionTo(WarehouseStatus next) {
        return switch (this) {
            case ACTIVE -> next == INACTIVE || next == SUSPENDED;
            case INACTIVE -> next == ACTIVE || next == SUSPENDED;
            case SUSPENDED -> next == ACTIVE;
        };
    }

    public boolean canFulfill() {
        return this == ACTIVE;
    }
}

