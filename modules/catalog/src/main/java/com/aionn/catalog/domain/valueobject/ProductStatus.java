package com.aionn.catalog.domain.valueobject;

public enum ProductStatus {
    DRAFT,
    PENDING_REVIEW,
    PUBLISHED,
    HIDDEN,
    REJECTED,
    DELETED,
    TAKEN_DOWN;

    public boolean canTransitionTo(ProductStatus next) {
        return switch (this) {
            case DRAFT -> next == PENDING_REVIEW || next == PUBLISHED || next == REJECTED || next == HIDDEN
                    || next == DELETED;
            case PENDING_REVIEW -> next == PUBLISHED || next == REJECTED || next == DRAFT || next == DELETED;
            case PUBLISHED -> next == HIDDEN || next == TAKEN_DOWN || next == DELETED;
            case REJECTED -> next == DRAFT || next == PENDING_REVIEW || next == DELETED;
            case HIDDEN -> next == PUBLISHED || next == DRAFT || next == DELETED;
            case DELETED -> next == PUBLISHED || next == HIDDEN || next == DRAFT || next == REJECTED
                    || next == PENDING_REVIEW;
            case TAKEN_DOWN -> false;
        };
    }

    public boolean isSearchable() {
        return this == PUBLISHED;
    }
}
