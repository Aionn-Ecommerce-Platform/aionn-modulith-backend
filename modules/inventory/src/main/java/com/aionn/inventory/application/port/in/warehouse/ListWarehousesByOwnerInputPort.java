package com.aionn.inventory.application.port.in.warehouse;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.warehouse.query.ListWarehousesByOwnerQuery;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseResult;

public interface ListWarehousesByOwnerInputPort {
    PageResult<WarehouseResult> execute(ListWarehousesByOwnerQuery query);
}
