package com.aionn.payment.application.dto.payment.query;

import java.time.Instant;


public record ListAdminPaymentsQuery(
        String status,
        String gateway,
        String search,
        Instant from,
        Instant to,
        int page,
        int size) {
}
