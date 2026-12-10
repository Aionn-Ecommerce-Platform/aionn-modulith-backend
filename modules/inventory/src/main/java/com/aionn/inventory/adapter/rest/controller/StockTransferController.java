package com.aionn.inventory.adapter.rest.controller;

import com.aionn.inventory.adapter.rest.dto.transfer.request.CancelTransferRequest;
import com.aionn.inventory.adapter.rest.dto.transfer.request.CompleteTransferRequest;
import com.aionn.inventory.adapter.rest.dto.transfer.request.InitiateTransferRequest;
import com.aionn.inventory.adapter.rest.dto.transfer.response.StockTransferResponse;
import com.aionn.inventory.adapter.rest.mapper.transfer.StockTransferDtoMapper;
import com.aionn.inventory.application.dto.transfer.result.StockTransferResult;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.port.in.transfer.CancelTransferInputPort;
import com.aionn.inventory.application.port.in.transfer.CompleteTransferInputPort;
import com.aionn.inventory.application.port.in.transfer.GetTransferInputPort;
import com.aionn.inventory.application.port.in.transfer.InitiateTransferInputPort;
import com.aionn.inventory.application.port.in.transfer.ListTransfersInputPort;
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
@RequestMapping("/api/v1/inventory/transfers")
@RequiredArgsConstructor
@Tag(name = "Inventory - Transfer", description = "Stock transfer between warehouses")
public class StockTransferController {

    private final InitiateTransferInputPort initiateTransferInputPort;
    private final CompleteTransferInputPort completeTransferInputPort;
    private final CancelTransferInputPort cancelTransferInputPort;
    private final GetTransferInputPort getTransferInputPort;
    private final ListTransfersInputPort listTransfersInputPort;

    private final StockTransferDtoMapper dtoMapper;

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Initiate transfer")
    public ResponseEntity<ApiResponse<StockTransferResponse>> initiate(
            Authentication authentication,
            @Valid @RequestBody InitiateTransferRequest request) {
        StockTransferResult result = initiateTransferInputPort.execute(
                dtoMapper.toInitiateTransferCommand(authentication.getName(), request));
        return ApiResponse.createdResponse("Transfer initiated", dtoMapper.toResponse(result));
    }

    @PostMapping("/{transferId}/complete")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Complete transfer")
    public ResponseEntity<ApiResponse<StockTransferResponse>> complete(
            Authentication authentication,
            @PathVariable String transferId,
            @Valid @RequestBody CompleteTransferRequest request) {
        StockTransferResult result = completeTransferInputPort.execute(
                dtoMapper.toCompleteTransferCommand(authentication.getName(), transferId, request));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Transfer completed"));
    }

    @PostMapping("/{transferId}/cancel")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Cancel transfer", description = "Cancel an in-flight transfer; refunds source")
    public ResponseEntity<ApiResponse<StockTransferResponse>> cancel(
            Authentication authentication,
            @PathVariable String transferId,
            @Valid @RequestBody CancelTransferRequest request) {
        StockTransferResult result = cancelTransferInputPort.execute(
                dtoMapper.toCancelTransferCommand(authentication.getName(), transferId, request));
        return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Transfer cancelled"));
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List transfers for the authenticated merchant")
    public ResponseEntity<ApiResponse<List<StockTransferResponse>>> list(
            Authentication authentication,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageResult<StockTransferResult> result = listTransfersInputPort.execute(
                authentication.getName(), status, OffsetPagination.of(page, size));
        return ResponseEntity.ok(ApiResponse.successWithPaging(
                dtoMapper.toResponses(result.content()),
                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                "Transfers fetched"));
    }

    @GetMapping("/{transferId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get transfer details")
    public ResponseEntity<ApiResponse<StockTransferResponse>> get(
            Authentication authentication,
            @PathVariable String transferId) {
        return ResponseEntity.ok(ApiResponse.success(
                dtoMapper.toResponse(getTransferInputPort.execute(authentication.getName(), transferId)),
                "Transfer details fetched"));
    }
}
