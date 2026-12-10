package com.aionn.inventory.application.dto.warehouse.query;

public record ListWarehousesByAdminQuery(
        String status,
        String search,
        int page,
        int size) {
}
