package com.aionn.contracts.port.payment;

import java.time.Instant;
import java.util.List;

// Read-only view of a buyer's verified stored payment methods for trusted internal callers.
public interface SavedPaymentMethodQueryPort {

    List<SavedPaymentMethod> listVerifiedForUser(String userId);

    record SavedPaymentMethod(
            String methodId,
            String provider,
            String last4Digits,
            String status,
            Instant verifiedAt) {
    }
}
