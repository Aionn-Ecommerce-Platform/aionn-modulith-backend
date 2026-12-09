package com.aionn.identity.adapter.rest.dto.kyc.response;

public record KycVerificationSessionResponse(
        String kycId,
        String provider,
        String reference,
        String verificationUrl,
        int expiresInSeconds,
        boolean sandbox) {
}
