package com.aionn.identity.infrastructure.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "identity.consent")
public record ConsentProperties(
        @DefaultValue("1.0") String termsVersion,
        @DefaultValue("1.0") String privacyVersion,
        @DefaultValue("marketing-v1") String marketingVersion) {
}
