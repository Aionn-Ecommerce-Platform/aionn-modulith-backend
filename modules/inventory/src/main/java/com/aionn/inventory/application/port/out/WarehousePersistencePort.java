package com.aionn.inventory.application.port.out;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.domain.model.Warehouse;
import com.aionn.inventory.domain.valueobject.WarehouseStatus;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

import java.util.List;
import java.util.Optional;

public interface WarehousePersistencePort {

    Warehouse save(Warehouse warehouse);

    Optional<Warehouse> findById(String warehouseId);

    List<Warehouse> findByMerchantOrderByPriority(String merchantId);

    PageResult<Warehouse> searchByMerchant(
            String merchantId, String status, String search, OffsetPagination pagination);

    PageResult<Warehouse> searchAll(String status, String search, OffsetPagination pagination);

    long countByMerchant(String merchantId);

    long countByMerchantAndStatus(String merchantId, WarehouseStatus status);
}

