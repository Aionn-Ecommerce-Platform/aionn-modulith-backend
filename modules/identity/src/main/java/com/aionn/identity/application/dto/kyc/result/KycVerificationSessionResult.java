package com.aionn.identity.application.dto.kyc.result;

public record KycVerificationSessionResult(
        String kycId,
        String provider,
        String reference,
        String verificationUrl,
        int expiresInSeconds,
        boolean sandbox) {
    @Override
    public String toString() {
        return "KycVerificationSessionResult[kycId=%s, provider=%s, reference=%s, verificationUrl=***, expiresInSeconds=%s, sandbox=%s]"
                .formatted(kycId, provider, reference, expiresInSeconds, sandbox);
    }
}
