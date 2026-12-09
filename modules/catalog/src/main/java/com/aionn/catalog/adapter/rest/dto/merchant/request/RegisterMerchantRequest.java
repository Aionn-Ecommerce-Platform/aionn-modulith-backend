package com.aionn.catalog.adapter.rest.dto.merchant.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterMerchantRequest(
        @NotBlank @Size(min = 3, max = 150) String name,
        @Size(max = 2000) String description,
        @NotBlank @Size(max = 10) String provinceCode,
        @NotBlank @Size(max = 20) String businessType,
        @Size(max = 50) String taxCode,
        @NotBlank @Size(max = 500) String pickupAddress,
        @NotBlank @Size(max = 30) String contactPhone,
        boolean acceptSellerTerms) {
}
