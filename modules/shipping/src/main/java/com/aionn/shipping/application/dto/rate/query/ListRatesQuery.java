package com.aionn.shipping.application.dto.rate.query;

public record ListRatesQuery(
        String zoneCode,
        int page,
        int size) {
}
