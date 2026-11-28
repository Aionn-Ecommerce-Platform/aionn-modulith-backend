package com.aionn.inventory.application.port.in.warehouse;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.warehouse.query.ListWarehousesByAdminQuery;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseResult;

public interface ListWarehousesByAdminInputPort {
    PageResult<WarehouseResult> execute(ListWarehousesByAdminQuery query);
}
