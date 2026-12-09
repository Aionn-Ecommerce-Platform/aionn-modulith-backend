package com.aionn.identity.infrastructure.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import com.aionn.identity.domain.valueobject.KycProvider;

@ConfigurationProperties(prefix = "identity.kyc")
public record KycProperties(
        @DefaultValue("SHUFTI") KycProvider provider,
        Shufti shufti) {

    public boolean isShuftiEnabled() {
        return provider == KycProvider.SHUFTI;
    }

    public boolean usesManagedProvider() {
        return isShuftiEnabled();
    }

    public record Shufti(
            @DefaultValue("https://api.shuftipro.com") String baseUrl,
            String clientId,
            String secretKey,
            String callbackUrl,
            String redirectUrl,
            @DefaultValue("true") boolean sandbox,
            @DefaultValue("60") int ttlMinutes) {
    }
}
