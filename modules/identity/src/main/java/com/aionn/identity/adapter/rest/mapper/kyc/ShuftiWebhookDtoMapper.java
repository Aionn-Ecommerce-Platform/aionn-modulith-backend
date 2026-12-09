package com.aionn.identity.adapter.rest.mapper.kyc;

import com.aionn.identity.application.dto.kyc.command.ShuftiWebhookCommand;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Locale;

/**
 * Maps Shufti callback events to the provider-neutral webhook command.
 */
@Component
@RequiredArgsConstructor
public class ShuftiWebhookDtoMapper {

    private final ObjectMapper objectMapper;

    public ShuftiWebhookCommand toCommand(byte[] rawBody, String signature) throws IOException {
        JsonNode payload = objectMapper.readTree(rawBody);
        String event = text(payload, "event");
        return new ShuftiWebhookCommand(
                rawBody,
                signature,
                text(payload, "reference"),
                statusFor(event),
                answerFor(event),
                text(payload, "declined_reason"),
                text(payload, "reference"),
                selectedDocumentType(payload),
                faceMatchScore(payload),
                declinedCodes(payload));
    }

    private Integer faceMatchScore(JsonNode payload) {
        JsonNode score = payload.path("verification_data").path("document").path("face_match_confidence");
        return score.isNumber() ? score.asInt() : null;
    }

    private String declinedCodes(JsonNode payload) {
        JsonNode codes = payload.path("declined_codes");
        if (codes.isArray() && codes.size() > 0) {
            return codes.toString();
        }
        JsonNode services = payload.path("services_declined_codes");
        if (services.isObject() && services.size() > 0) {
            return services.toString();
        }
        return null;
    }

    private String selectedDocumentType(JsonNode payload) {
        JsonNode selected = payload.path("verification_data").path("document").path("selected_type");
        if (!selected.isArray() || selected.size() == 0) {
            selected = payload.path("verification_data").path("document_two").path("selected_type");
        }
        if (selected.isArray() && selected.size() > 0) {
            return normalizeDocumentType(selected.get(0).asText(null));
        }
        return normalizeDocumentType(text(
                payload.path("additional_data").path("document").path("proof"),
                "document_type"));
    }

    private String normalizeDocumentType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "id_card", "id_card_front", "id_card_back" -> "ID_CARD";
            case "passport", "p" -> "PASSPORT";
            case "driving_license", "driving_licence" -> "DRIVER_LICENSE";
            default -> raw.trim().toUpperCase(Locale.ROOT);
        };
    }

    private static String statusFor(String event) {
        if (event == null) {
            return "unknown";
        }
        return switch (event.trim().toLowerCase(Locale.ROOT)) {
            case "verification.accepted" -> "accepted";
            case "verification.declined" -> "declined";
            case "verification.cancelled" -> "cancelled";
            case "request.timeout" -> "timeout";
            case "review.pending" -> "review.pending";
            default -> event;
        };
    }

    private static String answerFor(String event) {
        if (event == null) {
            return null;
        }
        return switch (event.trim().toLowerCase(Locale.ROOT)) {
            case "verification.accepted" -> "GREEN";
            case "verification.declined", "verification.cancelled", "request.timeout" -> "RED";
            default -> null;
        };
    }

    private static String text(JsonNode node, String fieldName) {
        JsonNode value = node.path(fieldName);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }
}
