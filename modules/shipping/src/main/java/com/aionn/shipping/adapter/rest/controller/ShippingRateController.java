package com.aionn.shipping.adapter.rest.controller;

import com.aionn.shipping.adapter.rest.dto.rate.request.ConfigureRateRequest;
import com.aionn.shipping.adapter.rest.dto.rate.request.UpdateRateRequest;
import com.aionn.shipping.adapter.rest.dto.rate.response.ShippingRateResponse;
import com.aionn.shipping.adapter.rest.mapper.rate.ShippingRateDtoMapper;
import com.aionn.shipping.application.dto.common.PageResult;
import com.aionn.shipping.application.dto.rate.command.ConfigureRateCommand;
import com.aionn.shipping.application.dto.rate.command.UpdateRateCommand;
import com.aionn.shipping.application.dto.rate.result.ShippingRateResult;
import com.aionn.shipping.application.port.in.rate.ConfigureRateInputPort;
import com.aionn.shipping.application.port.in.rate.ListRatesInputPort;
import com.aionn.shipping.application.port.in.rate.UpdateRateInputPort;
import com.aionn.shipping.application.port.in.rate.GetRateInputPort;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/shipping/rates")
@RequiredArgsConstructor
@Tag(name = "Shipping - Rate", description = "System Admin shipping rate configuration")
public class ShippingRateController {

    private final ConfigureRateInputPort configureRateInputPort;
    private final UpdateRateInputPort updateRateInputPort;
    private final GetRateInputPort getRateInputPort;
    private final ListRatesInputPort listRatesInputPort;
    private final ShippingRateDtoMapper shippingRateDtoMapper;

    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
    @Operation(summary = "Configure rate")
    public ResponseEntity<ApiResponse<ShippingRateResponse>> configure(
            @Valid @RequestBody ConfigureRateRequest request) {
        ConfigureRateCommand command = shippingRateDtoMapper.toCommand(request);
        ShippingRateResult result = configureRateInputPort.execute(command);
        return ApiResponse.createdResponse("Shipping rate configured", shippingRateDtoMapper.toResponse(result));
    }

    @PutMapping("/{rateId}")
    @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
    @Operation(summary = "Update rate")
    public ResponseEntity<ApiResponse<ShippingRateResponse>> update(
            @PathVariable String rateId,
            @Valid @RequestBody UpdateRateRequest request) {
        UpdateRateCommand command = shippingRateDtoMapper.toCommand(request, rateId);
        ShippingRateResult result = updateRateInputPort.execute(command);
        return ResponseEntity.ok(ApiResponse.success(shippingRateDtoMapper.toResponse(result), "Shipping rate updated"));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
    @Operation(summary = "List rates", description = "Paged rate configuration, optionally filtered by zone code")
    public ResponseEntity<ApiResponse<List<ShippingRateResponse>>> list(
            @RequestParam(required = false) String zoneCode,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageResult<ShippingRateResult> result = listRatesInputPort.execute(
                shippingRateDtoMapper.toListQuery(zoneCode, page, size));
        return ResponseEntity.ok(ApiResponse.successWithPaging(
                shippingRateDtoMapper.toResponses(result.content()),
                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                "Shipping rates fetched"));
    }

    @GetMapping("/{rateId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get rate")
    public ResponseEntity<ApiResponse<ShippingRateResponse>> get(@PathVariable String rateId) {
        ShippingRateResult result = getRateInputPort.execute(rateId);
        return ResponseEntity.ok(ApiResponse.success(shippingRateDtoMapper.toResponse(result), "Rate fetched"));
    }
}
