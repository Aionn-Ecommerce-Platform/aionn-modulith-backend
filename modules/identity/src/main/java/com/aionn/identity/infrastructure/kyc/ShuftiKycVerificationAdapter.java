package com.aionn.identity.infrastructure.kyc;

import com.aionn.identity.application.port.out.kyc.ExternalKycVerificationPort;
import com.aionn.identity.domain.exception.IdentityErrorCode;
import com.aionn.identity.domain.exception.IdentityException;
import com.aionn.identity.domain.model.IdentityUser;
import com.aionn.identity.infrastructure.config.properties.KycProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "identity.kyc", name = "provider", havingValue = "shufti")
public class ShuftiKycVerificationAdapter implements ExternalKycVerificationPort {

    private static final String PROVIDER = "shufti";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    private final KycProperties kycProperties;
    private final ObjectMapper objectMapper;
    private final RestClient.Builder clientBuilder;

    @Autowired
    public ShuftiKycVerificationAdapter(KycProperties kycProperties, ObjectMapper objectMapper) {
        this(kycProperties, objectMapper, defaultClientBuilder());
    }

    ShuftiKycVerificationAdapter(
            KycProperties kycProperties,
            ObjectMapper objectMapper,
            RestClient.Builder clientBuilder) {
        this.kycProperties = kycProperties;
        this.objectMapper = objectMapper;
        this.clientBuilder = clientBuilder;
    }

    private static RestClient.Builder defaultClientBuilder() {
        var settings = HttpClientSettings.defaults()
                .withConnectTimeout(CONNECT_TIMEOUT)
                .withReadTimeout(READ_TIMEOUT);
        return RestClient.builder()
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings));
    }

    @Override
    public ExternalKycApplicant createApplicant(IdentityUser user, String kycId, String docType) {
        // Shufti has no applicant resource; the KYC id is the request reference.
        return new ExternalKycApplicant(PROVIDER, kycId, "pending", kycId);
    }

    @Override
    public ExternalKycSession generateVerificationSession(
            IdentityUser user, String kycId, String providerApplicantId) {
        KycProperties.Shufti config = requireConfig();
        String reference = providerApplicantId == null || providerApplicantId.isBlank()
                ? kycId
                : providerApplicantId;

        Map<String, Object> document = new LinkedHashMap<>();
        document.put("proof", "");
        document.put("supported_types", List.of("id_card", "passport", "driving_license"));
        document.put("allow_offline", "1");
        document.put("allow_online", "1");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reference", reference);
        if (hasText(config.callbackUrl())) {
            body.put("callback_url", config.callbackUrl());
        }
        if (hasText(config.redirectUrl())) {
            body.put("redirect_url", config.redirectUrl());
        }
        if (hasText(user.getEmail())) {
            body.put("email", user.getEmail());
        }
        body.put("country", "VN");
        body.put("language", "EN");
        body.put("verification_mode", "any");
        body.put("ttl", config.ttlMinutes());
        body.put("document", document);
        body.put("face", Map.of("proof", ""));

        JsonNode response = execute(config, "/", body, true);
        String verificationUrl = text(response, "verification_url");
        if (verificationUrl == null || verificationUrl.isBlank()) {
            throw new IdentityException(IdentityErrorCode.KYC_PROVIDER_ERROR,
                    "Shufti verification URL is missing");
        }

        return new ExternalKycSession(
                PROVIDER,
                text(response, "reference") != null ? text(response, "reference") : reference,
                verificationUrl,
                Math.max(1, config.ttlMinutes()) * 60,
                config.sandbox());
    }

    @Override
    public Optional<ExternalKycReview> fetchReview(String reference) {
        KycProperties.Shufti config = requireConfig();
        JsonNode response = execute(config, "/status", Map.of("reference", reference), true);
        return toReview(response);
    }

    @Override
    public void verifyWebhookSignature(byte[] payload, String signature, String algorithm) {
        KycProperties.Shufti config = requireConfig();
        if (!hasText(config.secretKey())) {
            throw new IdentityException(IdentityErrorCode.KYC_PROVIDER_NOT_CONFIGURED,
                    "Shufti secret key is not configured");
        }
        if (!hasText(signature)) {
            throw new IdentityException(IdentityErrorCode.KYC_WEBHOOK_SIGNATURE_INVALID);
        }

        String raw = new String(payload, StandardCharsets.UTF_8);
        String bodySignature = sha256Hex(raw + sha256Hex(config.secretKey()));
        String legacySignature = sha256Hex(raw + config.secretKey());
        if (!constantTimeEquals(bodySignature, signature)
                && !constantTimeEquals(legacySignature, signature)) {
            throw new IdentityException(IdentityErrorCode.KYC_WEBHOOK_SIGNATURE_INVALID);
        }
    }

    private JsonNode execute(
            KycProperties.Shufti config, String path, Map<String, Object> body, boolean verifySignature) {
        String bodyJson = toJson(body);
        RestClient client = clientBuilder.clone().baseUrl(config.baseUrl()).build();
        try {
            ResponseEntity<String> response = client.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .headers(headers -> headers.setBasicAuth(config.clientId(), config.secretKey()))
                    .body(bodyJson)
                    .retrieve()
                    .toEntity(String.class);

            String responseBody = response.getBody() == null ? "{}" : response.getBody();
            if (verifySignature) {
                String signature = response.getHeaders().getFirst("Signature");
                if (hasText(signature)) {
                    verifyWebhookSignature(
                            responseBody.getBytes(StandardCharsets.UTF_8), signature, "SHA256");
                }
            }
            return objectMapper.readTree(responseBody);
        } catch (IdentityException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Shufti request failed for path {}", path, ex);
            throw new IdentityException(IdentityErrorCode.KYC_PROVIDER_ERROR,
                    "Failed to call Shufti for " + path);
        }
    }

    private Optional<ExternalKycReview> toReview(JsonNode payload) {
        String event = text(payload, "event");
        if (event == null || event.isBlank()) {
            return Optional.empty();
        }
        String reference = text(payload, "reference");
        String reason = text(payload, "declined_reason");
        String documentType = selectedDocumentType(payload);
        Integer faceMatchScore = faceMatchScore(payload);
        String declinedCodes = declinedCodes(payload);
        return switch (event.trim().toLowerCase(Locale.ROOT)) {
            case "verification.accepted" ->
                    Optional.of(new ExternalKycReview("accepted", "GREEN", null, reference,
                            documentType, faceMatchScore, declinedCodes));
            case "verification.declined" ->
                    Optional.of(new ExternalKycReview("declined", "RED", reason, reference,
                            documentType, faceMatchScore, declinedCodes));
            case "verification.cancelled" ->
                    Optional.of(new ExternalKycReview("cancelled", "RED",
                            "Verification was cancelled", reference,
                            documentType, faceMatchScore, declinedCodes));
            case "request.timeout" ->
                    Optional.of(new ExternalKycReview("timeout", "RED",
                            "Verification timed out", reference,
                            documentType, faceMatchScore, declinedCodes));
            case "review.pending" ->
                    Optional.of(new ExternalKycReview("review.pending", null, null, reference,
                            documentType, faceMatchScore, declinedCodes));
            default ->
                    Optional.of(new ExternalKycReview(event, null, null, reference,
                            documentType, faceMatchScore, declinedCodes));
        };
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
        if (!hasText(raw)) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "id_card", "id_card_front", "id_card_back" -> "ID_CARD";
            case "passport", "p" -> "PASSPORT";
            case "driving_license", "driving_licence" -> "DRIVER_LICENSE";
            default -> raw.trim().toUpperCase(Locale.ROOT);
        };
    }

    private KycProperties.Shufti requireConfig() {
        KycProperties.Shufti config = kycProperties.shufti();
        if (config == null || !hasText(config.clientId()) || !hasText(config.secretKey())) {
            throw new IdentityException(IdentityErrorCode.KYC_PROVIDER_NOT_CONFIGURED,
                    "Shufti client id or secret key is missing");
        }
        return config;
    }

    private String toJson(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            throw new IdentityException(IdentityErrorCode.KYC_PROVIDER_ERROR,
                    "Failed to serialize Shufti request");
        }
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception ex) {
            throw new IdentityException(IdentityErrorCode.KYC_PROVIDER_ERROR,
                    "Failed to hash Shufti payload");
        }
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII),
                actual.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }

    private static String text(JsonNode node, String fieldName) {
        JsonNode value = node.path(fieldName);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
