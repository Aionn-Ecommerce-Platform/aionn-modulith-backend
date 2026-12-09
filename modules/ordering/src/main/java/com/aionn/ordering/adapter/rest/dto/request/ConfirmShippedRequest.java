package com.aionn.ordering.adapter.rest.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmShippedRequest(@NotBlank String shipmentId,
        @NotBlank @Size(max = 500) String reason) {

    public ConfirmShippedRequest(String shipmentId) {
        this(shipmentId, null);
    }
}

