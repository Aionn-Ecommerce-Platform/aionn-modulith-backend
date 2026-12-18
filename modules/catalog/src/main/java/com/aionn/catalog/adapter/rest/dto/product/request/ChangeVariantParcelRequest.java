package com.aionn.catalog.adapter.rest.dto.product.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;





public record ChangeVariantParcelRequest(
        @NotNull @Positive Integer weightGram,
        BigDecimal lengthCm,
        BigDecimal widthCm,
        BigDecimal heightCm) {
}
