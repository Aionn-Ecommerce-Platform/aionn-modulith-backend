package com.aionn.inventory.adapter.rest.mapper.warehouse;

import com.aionn.inventory.adapter.rest.dto.warehouse.request.AdjustPriorityRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.AdminReasonRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.ChangeWarehouseStatusRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.CreateWarehouseRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.UpdateWarehouseAddressRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.response.WarehouseResponse;
import com.aionn.inventory.adapter.rest.dto.warehouse.response.WarehouseStatsResponse;
import com.aionn.inventory.application.dto.warehouse.command.AdjustPriorityCommand;
import com.aionn.inventory.application.dto.warehouse.command.ChangeStatusCommand;
import com.aionn.inventory.application.dto.warehouse.command.CreateWarehouseCommand;
import com.aionn.inventory.application.dto.warehouse.command.LiftSuspensionCommand;
import com.aionn.inventory.application.dto.warehouse.command.SuspendWarehouseCommand;
import com.aionn.inventory.application.dto.warehouse.command.UpdateWarehouseAddressCommand;
import com.aionn.inventory.application.dto.warehouse.query.ListWarehousesByAdminQuery;
import com.aionn.inventory.application.dto.warehouse.query.ListWarehousesByOwnerQuery;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseResult;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseStatsResult;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface WarehouseDtoMapper {

    CreateWarehouseCommand toCreateWarehouseCommand(String merchantId, CreateWarehouseRequest request);

    UpdateWarehouseAddressCommand toUpdateAddressCommand(
            String warehouseId, String ownerId, UpdateWarehouseAddressRequest request);

    ChangeStatusCommand toChangeStatusCommand(String warehouseId, String ownerId, ChangeWarehouseStatusRequest request);

    AdjustPriorityCommand toAdjustPriorityCommand(String warehouseId, String ownerId, AdjustPriorityRequest request);

    SuspendWarehouseCommand toSuspendWarehouseCommand(String warehouseId, String adminId, AdminReasonRequest request);

    WarehouseResponse toResponse(WarehouseResult result);

    WarehouseStatsResponse toStatsResponse(WarehouseStatsResult result);

    List<WarehouseResponse> toResponses(List<WarehouseResult> results);

    default LiftSuspensionCommand toLiftSuspensionCommand(String warehouseId, String adminId) {
        return new LiftSuspensionCommand(warehouseId, adminId);
    }

    default ListWarehousesByOwnerQuery toListByOwnerQuery(
            String merchantId, String status, String search, int page, int size) {
        return new ListWarehousesByOwnerQuery(merchantId, status, search, page, size);
    }

    default ListWarehousesByAdminQuery toListByAdminQuery(
            String status, String search, int page, int size) {
        return new ListWarehousesByAdminQuery(status, search, page, size);
    }
}
