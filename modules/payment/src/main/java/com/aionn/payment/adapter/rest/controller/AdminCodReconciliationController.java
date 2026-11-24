package com.aionn.payment.adapter.rest.controller;

import com.aionn.payment.adapter.rest.dto.payout.request.ReconcileCodRequest;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;
import com.aionn.payment.application.service.CodReconciliationService;
import com.aionn.platform.web.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

    private final CodReconciliationService codReconciliationService;

    @GetMapping
    @Operation(summary = "List COD reconciliation records")
    public ResponseEntity<ApiResponse<List<CodReconciliationResult>>> list(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(
                codReconciliationService.list(status), "COD reconciliations fetched"));
    }

    @PostMapping("/{codId}/reconcile")
    @Operation(summary = "Record carrier COD remittance")
    public ResponseEntity<ApiResponse<CodReconciliationResult>> reconcile(
            @PathVariable String codId,
            @Valid @RequestBody ReconcileCodRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                codReconciliationService.reconcile(codId, request.collectedAmount(),
                        request.carrierFee(), request.remittanceRef(), request.note()),
                "COD reconciliation updated"));
    }
}
