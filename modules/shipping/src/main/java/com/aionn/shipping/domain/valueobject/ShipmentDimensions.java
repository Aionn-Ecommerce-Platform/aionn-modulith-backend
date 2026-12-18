package com.aionn.shipping.domain.valueobject;

import java.math.RoundingMode;

import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.exception.ShippingException;
import java.math.BigDecimal;

public record ShipmentDimensions(
        int weightGram,
        BigDecimal lengthCm,
        BigDecimal widthCm,
        BigDecimal heightCm) {






    public static final int DOMESTIC_VOLUMETRIC_DIVISOR = 6000;

    public ShipmentDimensions {
        if (weightGram <= 0) {
            throw new ShippingException(ShippingErrorCode.INVALID_ARGUMENT, "weight must be > 0");
        }
        if (lengthCm != null && lengthCm.signum() <= 0
                || widthCm != null && widthCm.signum() <= 0
                || heightCm != null && heightCm.signum() <= 0) {
            throw new ShippingException(ShippingErrorCode.INVALID_ARGUMENT,
                    "dimensions must be > 0 when provided");
        }
    }


    public int chargeableWeightGram() {
        return Math.max(weightGram, volumetricWeightGram());
    }

    public int volumetricWeightGram() {
        if (lengthCm == null || widthCm == null || heightCm == null
                || lengthCm.signum() <= 0 || widthCm.signum() <= 0 || heightCm.signum() <= 0) {
            return 0;
        }
        BigDecimal volumeCm3 = lengthCm.multiply(widthCm).multiply(heightCm);
        return volumeCm3
                .multiply(BigDecimal.valueOf(1000))
                .divide(BigDecimal.valueOf(DOMESTIC_VOLUMETRIC_DIVISOR), RoundingMode.CEILING)
                .intValue();
    }
}
