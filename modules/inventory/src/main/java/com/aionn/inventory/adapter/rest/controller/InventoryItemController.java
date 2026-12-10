package com.aionn.inventory.adapter.rest.controller;

import com.aionn.inventory.adapter.rest.dto.inventory.request.AuditInventoryRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.request.ConfigureSafetyStockRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.request.EmergencyLockRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.request.InitializeStockRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.request.ManualAdjustmentRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.request.TrackBatchAndExpiryRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.response.LowStockAlertResponse;
import com.aionn.inventory.adapter.rest.dto.inventory.response.InventoryItemResponse;
import com.aionn.inventory.adapter.rest.dto.inventory.response.InventoryStatsResponse;
import com.aionn.inventory.adapter.rest.dto.inventory.response.PublicInventoryItemResponse;
import com.aionn.inventory.adapter.rest.mapper.inventory.InventoryItemDtoMapper;
import com.aionn.inventory.adapter.rest.support.session.CurrentAdminId;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.inventory.result.InventoryItemResult;
import com.aionn.inventory.application.port.in.inventory.*;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.response.PageMetadata;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/items")
@RequiredArgsConstructor
@Tag(name = "Inventory - Item", description = "InventoryItem operations: initialize, safety stock, audit, lock")
public class InventoryItemController {

    private final InitializeStockInputPort initializeStockInputPort;
    private final ConfigureSafetyStockInputPort configureSafetyStockInputPort;
    private final ManualAdjustmentInputPort manualAdjustmentInputPort;
    private final EmergencyLockInputPort emergencyLockInputPort;
    private final EmergencyUnlockInputPort emergencyUnlockInputPort;
    private final AuditInventoryInputPort auditInventoryInputPort;
    private final TrackBatchAndExpiryInputPort trackBatchAndExpiryInputPort;
    private final ListInventoryItemsBySkuInputPort listInventoryItemsBySkuInputPort;
    private final ListInventoryItemsByWarehouseInputPort listInventoryItemsByWarehouseInputPort;
    private final GetInventoryWarehouseStatsInputPort getInventoryWarehouseStatsInputPort;
    private final GetAdminInventoryStatsInputPort getAdminInventoryStatsInputPort;
    private final GetInventoryItemInputPort getInventoryItemInputPort;
    private final GetMerchantLowStockInputPort getMerchantLowStockInputPort;
    private final ListAdminLowStockInputPort listAdminLowStockInputPort;
    private final ListAdminInventoryInputPort listAdminInventoryInputPort;

    private final InventoryItemDtoMapper dtoMapper;

    @GetMapping("/merchant/low-stock")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Low-stock alerts for the authenticated merchant")
    public ResponseEntity<ApiResponse<List<LowStockAlertResponse>>> merchantLowStock(
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                dtoMapper.toLowStockResponses(getMerchantLowStockInputPort.execute(authentication.getName())),
                "Low-stock alerts fetched"));
    }

    @GetMapping("/admin/low-stock")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "Paginated low-stock inventory across all merchants")
    public ResponseEntity<ApiResponse<List<InventoryItemResponse>>> adminLowStock(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageResult<InventoryItemResult> result = listAdminLowStockInputPort.execute(OffsetPagination.of(page, size));
        return ResponseEntity.ok(ApiResponse.successWithPaging(
                dtoMapper.toResponses(result.content()),
                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                "Low-stock inventory fetched"));
    }

    @GetMapping("/admin")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "Paginated inventory across all merchants")
    public ResponseEntity<ApiResponse<List<InventoryItemResponse>>> adminList(
            @RequestParam(required = false) String merchantId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String stockStatus,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageResult<InventoryItemResult> result = listAdminInventoryInputPort.execute(
                merchantId, search, stockStatus, OffsetPagination.of(page, size));
        return ResponseEntity.ok(ApiResponse.successWithPaging(
                dtoMapper.toResponses(result.content()),
                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                "Inventory fetched"));
    }

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Initialize stock")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> initialize(
            Authentication authentication,
            @Valid @RequestBody InitializeStockRequest request) {
        InventoryItemResult result = initializeStockInputPort.execute(
                dtoMapper.toInitializeStockCommand(authentication.getName(), request));
        return ApiResponse.createdResponse("Inventory initialized", dtoMapper.toResponse(result));
    }

    @PutMapping("/{skuId}/{warehouseId}/safety-stock")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Configure safety stock")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> configureSafetyStock(
            Authentication authentication,
            @PathVariable String skuId,
            @PathVariable String warehouseId,
            @Valid @RequestBody ConfigureSafetyStockRequest request) {
        InventoryItemResult result = configureSafetyStockInputPort.execute(
                dtoMapper.toConfigureSafetyStockCommand(authentication.getName(), skuId, warehouseId, request));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Safety stock configured"));
    }

    @PutMapping("/{skuId}/{warehouseId}/batch-expiry")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Track batch and expiry")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> trackBatchAndExpiry(
            Authentication authentication,
            @PathVariable String skuId,
            @PathVariable String warehouseId,
            @Valid @RequestBody TrackBatchAndExpiryRequest request) {
        InventoryItemResult result = trackBatchAndExpiryInputPort.execute(
                dtoMapper.toTrackBatchAndExpiryCommand(authentication.getName(), skuId, warehouseId, request));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Batch and expiry tracked"));
    }

    @PostMapping("/{skuId}/{warehouseId}/manual-adjustment")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Manual adjustment")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> manualAdjustment(
            Authentication authentication,
            @PathVariable String skuId,
            @PathVariable String warehouseId,
            @Valid @RequestBody ManualAdjustmentRequest request) {
        InventoryItemResult result = manualAdjustmentInputPort.execute(
                dtoMapper.toManualAdjustmentCommand(authentication.getName(), skuId, warehouseId, request));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Adjustment recorded"));
    }

    @PostMapping("/{skuId}/{warehouseId}/lock")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "Emergency lock")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> emergencyLock(
            @CurrentAdminId String adminId,
            @PathVariable String skuId,
            @PathVariable String warehouseId,
            @Valid @RequestBody EmergencyLockRequest request) {
        InventoryItemResult result = emergencyLockInputPort.execute(
                dtoMapper.toEmergencyLockCommand(adminId, skuId, warehouseId, request));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Inventory item locked"));
    }

    @PostMapping("/{skuId}/{warehouseId}/unlock")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "Emergency unlock", description = "Lifts an emergency lock")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> emergencyUnlock(
            @CurrentAdminId String adminId,
            @PathVariable String skuId,
            @PathVariable String warehouseId) {
        InventoryItemResult result = emergencyUnlockInputPort.execute(dtoMapper.toEmergencyUnlockCommand(
                adminId, skuId, warehouseId));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Inventory item unlocked"));
    }

    @PostMapping("/{skuId}/{warehouseId}/audit")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Record audit", description = "Reconcile system count with physical count")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> auditInventory(
            Authentication authentication,
            @PathVariable String skuId,
            @PathVariable String warehouseId,
            @Valid @RequestBody AuditInventoryRequest request) {
        InventoryItemResult result = auditInventoryInputPort.execute(
                dtoMapper.toAuditInventoryCommand(authentication.getName(), skuId, warehouseId, request));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Audit recorded"));
    }

    @GetMapping
    @Operation(summary = "List inventory items by SKU", description = "Public read for product detail stock summary")
    public ResponseEntity<ApiResponse<List<PublicInventoryItemResponse>>> listBySku(
            @RequestParam("skuId") String skuId) {
        return ResponseEntity.ok(
                ApiResponse.success(dtoMapper.toPublicResponses(listInventoryItemsBySkuInputPort.execute(skuId)),
                        "Inventory items fetched"));
    }

    @GetMapping("/admin/by-sku")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "List full inventory rows by SKU (admin)")
    public ResponseEntity<ApiResponse<List<InventoryItemResponse>>> adminListBySku(
            @RequestParam("skuId") String skuId) {
        return ResponseEntity.ok(
                ApiResponse.success(dtoMapper.toResponses(listInventoryItemsBySkuInputPort.execute(skuId)),
                        "Inventory items fetched"));
    }

    @GetMapping("/by-warehouse/{warehouseId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List inventory items in a warehouse",
            description = "Paginated list of inventory rows for the given warehouse. "
                    + "Only the warehouse owner can read its stock.")
    public ResponseEntity<ApiResponse<List<InventoryItemResponse>>> listByWarehouse(
            Authentication authentication,
            @PathVariable String warehouseId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String stockStatus,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        PageResult<InventoryItemResult> result = listInventoryItemsByWarehouseInputPort.execute(
                authentication.getName(), warehouseId, search, stockStatus,
                OffsetPagination.of(page, size));
        return ResponseEntity.ok(ApiResponse.successWithPaging(
                dtoMapper.toResponses(result.content()),
                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                "Inventory items fetched"));
    }

    @GetMapping("/by-warehouse/{warehouseId}/stats")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Inventory totals for a warehouse",
            description = "SKU count, physical/available/reserved quantities and alert counts.")
    public ResponseEntity<ApiResponse<InventoryStatsResponse>> warehouseStats(
            Authentication authentication,
            @PathVariable String warehouseId) {
        var stats = getInventoryWarehouseStatsInputPort.execute(authentication.getName(), warehouseId);
        return ResponseEntity.ok(ApiResponse.success(
                dtoMapper.toStatsResponse(stats),
                "Inventory stats fetched"));
    }

    @GetMapping("/admin/stats")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "Inventory totals across all warehouses")
    public ResponseEntity<ApiResponse<InventoryStatsResponse>> adminStats() {
        var stats = getAdminInventoryStatsInputPort.execute();
        return ResponseEntity.ok(ApiResponse.success(
                dtoMapper.toStatsResponse(stats),
                "Inventory stats fetched"));
    }

    @GetMapping("/{skuId}/{warehouseId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get inventory item",
            description = "Returns a single warehouse's stock; only the warehouse owner may read it.")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> get(
            Authentication authentication,
            @PathVariable String skuId,
            @PathVariable String warehouseId) {
        return ResponseEntity.ok(ApiResponse.success(
                dtoMapper.toResponse(getInventoryItemInputPort.execute(
                        authentication.getName(), skuId, warehouseId)),
                "Inventory item fetched"));
    }
}
