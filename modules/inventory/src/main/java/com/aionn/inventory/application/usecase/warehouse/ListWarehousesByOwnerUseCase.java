package com.aionn.inventory.application.usecase.warehouse;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.warehouse.query.ListWarehousesByOwnerQuery;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseResult;
import com.aionn.inventory.application.mapper.WarehouseResultMapper;
import com.aionn.inventory.application.port.in.warehouse.ListWarehousesByOwnerInputPort;
import com.aionn.inventory.application.service.WarehouseService;
import com.aionn.inventory.domain.model.Warehouse;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListWarehousesByOwnerUseCase implements ListWarehousesByOwnerInputPort {

    private final WarehouseService warehouseService;
    private final WarehouseResultMapper warehouseResultMapper;

    @Override
    @Transactional(readOnly = true)
    public PageResult<WarehouseResult> execute(ListWarehousesByOwnerQuery query) {
        PageResult<Warehouse> page = warehouseService.searchByOwner(
                query.ownerId(), query.status(), query.search(),
                OffsetPagination.of(query.page(), query.size()));
        return new PageResult<>(
                warehouseResultMapper.toResults(page.content()),
                page.page(),
                page.size(),
                page.returned(),
                page.totalElements());
    }
}
