package com.aionn.inventory.application.dto.warehouse.query;

public record ListWarehousesByOwnerQuery(
        String ownerId,
        String status,
        String search,
        int page,
        int size) {
}
