package com.aionn.identity.infrastructure.kyc;

import com.aionn.identity.application.port.out.kyc.ExternalKycVerificationPort;
import com.aionn.identity.domain.exception.IdentityException;
import com.aionn.identity.domain.model.IdentityUser;
import com.aionn.identity.domain.valueobject.KycProvider;
import com.aionn.identity.infrastructure.config.properties.KycProperties;
import com.aionn.sharedkernel.testing.fixture.TestClocks;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ShuftiKycVerificationAdapterTest {

    private static final String BASE_URL = "https://api.shuftipro.com";
    private static final String SECRET = "shufti-secret";

    private static final IdentityUser USER = IdentityUser.createNew(
            "user-1", "buyer@example.com", "+84912345678", "buyer", TestClocks.FIXED);

    @Test
    void createApplicantUsesKycIdAsReference() {
        ShuftiKycVerificationAdapter adapter = adapter(RestClient.builder());

        ExternalKycVerificationPort.ExternalKycApplicant applicant =
                adapter.createApplicant(USER, "kyc-1", "ID_CARD");

        assertThat(applicant.provider()).isEqualTo("shufti");
        assertThat(applicant.applicantId()).isEqualTo("kyc-1");
    }

    @Test
    void generateVerificationSessionReturnsHostedUrl() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"reference":"kyc-1","event":"request.pending",
                         "verification_url":"https://app.shuftipro.com/process/verification/abc"}
                        """, MediaType.APPLICATION_JSON));

        ShuftiKycVerificationAdapter adapter = adapter(builder);
        ExternalKycVerificationPort.ExternalKycSession session =
                adapter.generateVerificationSession(USER, "kyc-1", "kyc-1");

        assertThat(session.provider()).isEqualTo("shufti");
        assertThat(session.reference()).isEqualTo("kyc-1");
        assertThat(session.verificationUrl())
                .isEqualTo("https://app.shuftipro.com/process/verification/abc");
        assertThat(session.expiresInSeconds()).isEqualTo(3600);
        assertThat(session.sandbox()).isTrue();
        server.verify();
    }

    @Test
    void fetchReviewMapsAcceptedEvent() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/status"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"reference":"kyc-1","event":"verification.accepted",
                         "verification_data":{"document":{"selected_type":["passport"]}}}
                        """, MediaType.APPLICATION_JSON));

        var review = adapter(builder).fetchReview("kyc-1");

        assertThat(review).isPresent();
        assertThat(review.get().providerReviewStatus()).isEqualTo("accepted");
        assertThat(review.get().reviewAnswer()).isEqualTo("GREEN");
        assertThat(review.get().documentType()).isEqualTo("PASSPORT");
        server.verify();
    }

    @Test
    void verifiesCurrentAndLegacySignatures() {
        ShuftiKycVerificationAdapter adapter = adapter(RestClient.builder());
        String body = "{\"reference\":\"kyc-1\"}";

        String current = sha256(body + sha256(SECRET));
        String legacy = sha256(body + SECRET);

        assertThatCode(() -> adapter.verifyWebhookSignature(
                body.getBytes(StandardCharsets.UTF_8), current, "SHA256"))
                .doesNotThrowAnyException();
        assertThatCode(() -> adapter.verifyWebhookSignature(
                body.getBytes(StandardCharsets.UTF_8), legacy, "SHA256"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> adapter.verifyWebhookSignature(
                body.getBytes(StandardCharsets.UTF_8), "bad-signature", "SHA256"))
                .isInstanceOf(IdentityException.class);
    }

    private static ShuftiKycVerificationAdapter adapter(RestClient.Builder builder) {
        KycProperties properties = new KycProperties(
                KycProvider.SHUFTI,
                new KycProperties.Shufti(
                        BASE_URL, "client-id", SECRET,
                        "https://api.example.com/api/v1/kyc/webhooks/shufti",
                        "https://app.example.com/account/kyc", true, 60));
        return new ShuftiKycVerificationAdapter(properties, new ObjectMapper(), builder);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder result = new StringBuilder();
            for (byte b : digest.digest(value.getBytes(StandardCharsets.UTF_8))) {
                result.append(String.format("%02x", b));
            }
            return result.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
