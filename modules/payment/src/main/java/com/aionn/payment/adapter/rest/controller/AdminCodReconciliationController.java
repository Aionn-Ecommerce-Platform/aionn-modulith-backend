package com.aionn.payment.adapter.rest.controller;

import com.aionn.payment.adapter.rest.dto.payout.request.ReconcileCodRequest;
import com.aionn.payment.adapter.rest.dto.payout.response.CodReconciliationResponse;
import com.aionn.payment.adapter.rest.dto.payout.response.CodReconciliationStatsResponse;
import com.aionn.payment.adapter.rest.mapper.payout.PayoutDtoMapper;
import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;
import com.aionn.payment.application.port.in.payout.GetCodReconciliationStatsQueryPort;
import com.aionn.payment.application.port.in.payout.ListCodReconciliationsQueryPort;
import com.aionn.payment.application.port.in.payout.ReconcileCodInputPort;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.response.PageMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payments/admin/cod-reconciliations")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
@Tag(name = "Payment - COD reconciliation", description = "Carrier COD remittance reconciliation")
public class AdminCodReconciliationController {

    private final ListCodReconciliationsQueryPort listCodReconciliationsQueryPort;
    private final GetCodReconciliationStatsQueryPort getCodReconciliationStatsQueryPort;
    private final ReconcileCodInputPort reconcileCodInputPort;
    private final PayoutDtoMapper payoutDtoMapper;

    @GetMapping
    @Operation(summary = "List COD reconciliation records")
    public ResponseEntity<ApiResponse<List<CodReconciliationResponse>>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageResult<CodReconciliationResult> result =
                listCodReconciliationsQueryPort.execute(status, search, page, size);
        return ResponseEntity.ok(ApiResponse.successWithPaging(
                payoutDtoMapper.toCodResponses(result.content()),
                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                "COD reconciliations fetched"));
    }

    @GetMapping("/stats")
    @Operation(summary = "COD reconciliation counts")
    public ResponseEntity<ApiResponse<CodReconciliationStatsResponse>> stats() {
        return ResponseEntity.ok(ApiResponse.success(
                payoutDtoMapper.toCodStatsResponse(getCodReconciliationStatsQueryPort.execute()),
                "COD reconciliation stats fetched"));
    }

    @PostMapping("/{codId}/reconcile")
    @Operation(summary = "Record carrier COD remittance")
    public ResponseEntity<ApiResponse<CodReconciliationResponse>> reconcile(
            @PathVariable String codId,
            @Valid @RequestBody ReconcileCodRequest request) {
        CodReconciliationResult result = reconcileCodInputPort.execute(
                payoutDtoMapper.toCodCommand(codId, request));
        return ResponseEntity.ok(ApiResponse.success(
                payoutDtoMapper.toCodResponse(result), "COD reconciliation updated"));
    }
}
