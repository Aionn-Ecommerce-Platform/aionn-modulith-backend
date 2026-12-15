package com.aionn.identity.infrastructure.policy;

import com.aionn.identity.application.policy.ConsentPolicy;
import com.aionn.identity.application.port.out.legal.LegalDocumentPersistencePort;
import com.aionn.identity.domain.model.LegalDocument;
import com.aionn.identity.domain.valueobject.LegalDocumentType;
import com.aionn.identity.infrastructure.config.properties.ConsentProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SpringConsentPolicy implements ConsentPolicy {

    private static final String DEFAULT_LOCALE = "vi";

    private final ConsentProperties properties;
    private final LegalDocumentPersistencePort legalDocumentPersistencePort;

    @Override
    public String termsVersion() {
        return currentDocumentVersion(LegalDocumentType.TERMS_OF_SERVICE, properties.termsVersion());
    }

    @Override
    public String privacyVersion() {
        return currentDocumentVersion(LegalDocumentType.PRIVACY_POLICY, properties.privacyVersion());
    }

    @Override
    public String marketingVersion() {
        return properties.marketingVersion();
    }

    private String currentDocumentVersion(LegalDocumentType type, String fallback) {
        return legalDocumentPersistencePort.find(type, DEFAULT_LOCALE)
                .map(LegalDocument::version)
                .filter(version -> version != null && !version.isBlank())
                .orElse(fallback);
    }
}
