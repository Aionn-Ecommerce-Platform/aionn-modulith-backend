package com.aionn.inventory.domain.valueobject;










public enum ReservationStatus {
    RESERVED,
    COMMITTED,
    RELEASED,
    FAILED;

    public boolean canTransitionTo(ReservationStatus next) {
        return switch (this) {
            case RESERVED -> next == COMMITTED || next == RELEASED;
            case COMMITTED, RELEASED, FAILED -> false;
        };
    }
}

