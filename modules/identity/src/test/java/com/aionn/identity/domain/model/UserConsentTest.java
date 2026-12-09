package com.aionn.identity.domain.model;

import com.aionn.identity.domain.valueobject.ConsentType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class UserConsentTest {

    @Test
    void grantedAndNotRevokedIsActive() {
        UserConsent consent = UserConsent.builder()
                .id("c-1")
                .userId("u-1")
                .consentType(ConsentType.TERMS_OF_SERVICE)
                .version("v1")
                .granted(true)
                .agreedAt(Instant.now())
                .revokedAt(null)
                .ipAddress("127.0.0.1")
                .build();

        assertThat(consent.isActive()).isTrue();
        assertThat(consent.getConsentType()).isEqualTo(ConsentType.TERMS_OF_SERVICE);
        assertThat(consent.getVersion()).isEqualTo("v1");
    }

    @Test
    void grantedButRevokedIsNotActive() {
        UserConsent consent = UserConsent.builder()
                .id("c-1")
                .userId("u-1")
                .consentType(ConsentType.MARKETING)
                .granted(true)
                .agreedAt(Instant.now().minus(Duration.ofDays(2)))
                .revokedAt(Instant.now())
                .build();

        assertThat(consent.isActive()).isFalse();
    }

    @Test
    void notGrantedIsNotActive() {
        UserConsent consent = UserConsent.builder()
                .id("c-1")
                .userId("u-1")
                .consentType(ConsentType.MARKETING)
                .granted(false)
                .build();

        assertThat(consent.isActive()).isFalse();
    }
}
