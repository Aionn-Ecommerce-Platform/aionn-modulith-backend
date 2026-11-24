package com.aionn.promotion.adapter.rest.dto.voucher.request;

import jakarta.validation.constraints.NotNull;

public record SetVoucherActiveRequest(@NotNull Boolean active) {
}
