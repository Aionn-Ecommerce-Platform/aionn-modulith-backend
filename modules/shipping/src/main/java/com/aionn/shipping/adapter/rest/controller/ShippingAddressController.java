package com.aionn.shipping.adapter.rest.controller;

import com.aionn.platform.web.response.ApiResponse;
import com.aionn.shipping.adapter.rest.dto.address.request.ValidateAddressRequest;
import com.aionn.shipping.adapter.rest.dto.address.response.AddressValidationResponse;
import com.aionn.shipping.application.dto.address.command.ValidateShippingAddressCommand;
import com.aionn.shipping.application.dto.address.result.ValidatedShippingAddressResult;
import com.aionn.shipping.application.port.in.address.ValidateShippingAddressInputPort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shipping/address")
@RequiredArgsConstructor
@Tag(name = "Shipping - Address", description = "Carrier address resolution")
public class ShippingAddressController {

    private final ValidateShippingAddressInputPort validateShippingAddressInputPort;

    @PostMapping("/validate")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Validate that an address can be resolved by the carrier")
    public ResponseEntity<ApiResponse<AddressValidationResponse>> validate(
            @Valid @RequestBody ValidateAddressRequest request) {
        ValidatedShippingAddressResult result = validateShippingAddressInputPort.execute(
                new ValidateShippingAddressCommand(
                        request.provinceCode(), request.districtCode(), request.wardCode()));
        return ResponseEntity.ok(ApiResponse.success(new AddressValidationResponse(
                result.provinceName(),
                result.districtName(),
                result.wardName()), "Address resolved"));
    }
}
