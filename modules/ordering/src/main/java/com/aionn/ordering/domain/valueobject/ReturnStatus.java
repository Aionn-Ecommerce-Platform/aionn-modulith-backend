package com.aionn.ordering.domain.valueobject;










public enum ReturnStatus {
    REQUESTED,
    APPROVED,
    ITEM_RECEIVED,
    REJECTED,
    CANCELLED;

    public boolean canTransitionTo(ReturnStatus next) {
        return switch (this) {
            case REQUESTED -> next == APPROVED || next == REJECTED || next == CANCELLED;
            case APPROVED -> next == ITEM_RECEIVED || next == REJECTED;
            case ITEM_RECEIVED, REJECTED, CANCELLED -> false;
        };
    }
}

