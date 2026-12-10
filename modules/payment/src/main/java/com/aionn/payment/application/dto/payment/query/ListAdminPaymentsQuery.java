package com.aionn.payment.application.dto.payment.query;

import java.time.Instant;

/** Filters for the sysadmin payment list. */
public record ListAdminPaymentsQuery(
        String status,
        String gateway,
        String search,
        Instant from,
        Instant to,
        int page,
        int size) {
}
