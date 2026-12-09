package com.aionn.identity.application.dto.kyc.command;

import com.aionn.sharedkernel.application.command.Command;

public record ShuftiWebhookCommand(
        byte[] payload,
        String signature,
        String providerApplicantId,
        String providerReviewStatus,
        String reviewAnswer,
        String reason,
        String correlationId,
        String documentType,
        Integer faceMatchScore,
        String declinedCodes) implements Command {
}
