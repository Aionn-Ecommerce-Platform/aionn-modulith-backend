package com.aionn.identity.infrastructure.policy;

import com.aionn.identity.application.port.out.legal.LegalDocumentPersistencePort;
import com.aionn.identity.domain.model.LegalDocument;
import com.aionn.identity.domain.valueobject.LegalDocumentType;
import com.aionn.identity.infrastructure.config.properties.ConsentProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SpringConsentPolicyTest {

    @Mock
    private LegalDocumentPersistencePort legalDocumentPersistencePort;

    @Test
    void usesCurrentLegalDocumentVersions() {
        when(legalDocumentPersistencePort.find(LegalDocumentType.TERMS_OF_SERVICE, "vi"))
                .thenReturn(Optional.of(document(LegalDocumentType.TERMS_OF_SERVICE, "1.2")));
        when(legalDocumentPersistencePort.find(LegalDocumentType.PRIVACY_POLICY, "vi"))
                .thenReturn(Optional.of(document(LegalDocumentType.PRIVACY_POLICY, "1.1")));
        SpringConsentPolicy policy = new SpringConsentPolicy(
                new ConsentProperties("terms-v1", "privacy-v1", "marketing-v1"),
                legalDocumentPersistencePort);

        assertThat(policy.termsVersion()).isEqualTo("1.2");
        assertThat(policy.privacyVersion()).isEqualTo("1.1");
        assertThat(policy.marketingVersion()).isEqualTo("marketing-v1");
    }

    @Test
    void fallsBackToConfiguredVersionsWhenLegalDocumentIsMissingOrBlank() {
        when(legalDocumentPersistencePort.find(LegalDocumentType.TERMS_OF_SERVICE, "vi"))
                .thenReturn(Optional.empty());
        when(legalDocumentPersistencePort.find(LegalDocumentType.PRIVACY_POLICY, "vi"))
                .thenReturn(Optional.of(document(LegalDocumentType.PRIVACY_POLICY, " ")));
        SpringConsentPolicy policy = new SpringConsentPolicy(
                new ConsentProperties("1.0", "1.0", "marketing-v1"),
                legalDocumentPersistencePort);

        assertThat(policy.termsVersion()).isEqualTo("1.0");
        assertThat(policy.privacyVersion()).isEqualTo("1.0");
    }

    private static LegalDocument document(LegalDocumentType type, String version) {
        return new LegalDocument("doc-" + type.slug(), type, "vi", "title", "intro", version,
                List.of(new LegalDocument.Section("section", "body")), Instant.parse("2026-01-01T00:00:00Z"));
    }
}
