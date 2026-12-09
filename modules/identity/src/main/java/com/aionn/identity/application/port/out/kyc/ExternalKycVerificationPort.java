package com.aionn.identity.application.port.out.kyc;

import com.aionn.identity.domain.model.IdentityUser;

import java.util.Optional;

public interface ExternalKycVerificationPort {

    ExternalKycApplicant createApplicant(IdentityUser user, String kycId, String docType);

    ExternalKycSession generateVerificationSession(IdentityUser user, String kycId, String providerApplicantId);

    Optional<ExternalKycReview> fetchReview(String reference);

    void verifyWebhookSignature(byte[] payload, String signature, String algorithm);

    record ExternalKycApplicant(
            String provider,
            String applicantId,
            String reviewStatus,
            String correlationId) {
    }

    record ExternalKycSession(
            String provider,
            String reference,
            String verificationUrl,
            int expiresInSeconds,
            boolean sandbox) {
    }

    record ExternalKycReview(
            String providerReviewStatus,
            String reviewAnswer,
            String reason,
            String correlationId,
            String documentType,
            Integer faceMatchScore,
            String declinedCodes) {
    }
}
