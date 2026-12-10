package com.aionn.ucpcommerce.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UcpInternalProductionValidator {

    private final UcpInternalProperties properties;
    private final Environment environment;

    @PostConstruct
    void validate() {
        if (!environment.acceptsProfiles(Profiles.of("prod"))) {
            return;
        }
        if (properties.getToken() == null || properties.getToken().isBlank()) {
            throw new IllegalStateException("INTERNAL_UCP_TOKEN is required in production");
        }
        if (properties.getEventUrl() != null && !properties.getEventUrl().isBlank()
                && (properties.getToken() == null || properties.getToken().isBlank())) {
            throw new IllegalStateException("UCP event forwarding requires INTERNAL_UCP_TOKEN");
        }
    }
}
