package com.aionn.identity.application.dto.kyc.command;

import com.aionn.sharedkernel.application.command.Command;

import java.util.Arrays;
import java.util.Objects;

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

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ShuftiWebhookCommand other)) {
            return false;
        }
        return Arrays.equals(payload, other.payload)
                && Objects.equals(signature, other.signature)
                && Objects.equals(providerApplicantId, other.providerApplicantId)
                && Objects.equals(providerReviewStatus, other.providerReviewStatus)
                && Objects.equals(reviewAnswer, other.reviewAnswer)
                && Objects.equals(reason, other.reason)
                && Objects.equals(correlationId, other.correlationId)
                && Objects.equals(documentType, other.documentType)
                && Objects.equals(faceMatchScore, other.faceMatchScore)
                && Objects.equals(declinedCodes, other.declinedCodes);
    }

    @Override
    public int hashCode() {
        int result = Arrays.hashCode(payload);
        result = 31 * result + Objects.hashCode(signature);
        result = 31 * result + Objects.hashCode(providerApplicantId);
        result = 31 * result + Objects.hashCode(providerReviewStatus);
        result = 31 * result + Objects.hashCode(reviewAnswer);
        result = 31 * result + Objects.hashCode(reason);
        result = 31 * result + Objects.hashCode(correlationId);
        result = 31 * result + Objects.hashCode(documentType);
        result = 31 * result + Objects.hashCode(faceMatchScore);
        result = 31 * result + Objects.hashCode(declinedCodes);
        return result;
    }

    @Override
    public String toString() {
        return "ShuftiWebhookCommand[payload=" + Arrays.toString(payload)
                + ", signature=" + signature
                + ", providerApplicantId=" + providerApplicantId
                + ", providerReviewStatus=" + providerReviewStatus
                + ", reviewAnswer=" + reviewAnswer
                + ", reason=" + reason
                + ", correlationId=" + correlationId
                + ", documentType=" + documentType
                + ", faceMatchScore=" + faceMatchScore
                + ", declinedCodes=" + declinedCodes
                + "]";
    }
}
