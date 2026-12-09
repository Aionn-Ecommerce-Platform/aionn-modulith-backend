package com.aionn.ucpcommerce.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "internal.ucp")
public class UcpInternalProperties {

    private String token;
    private String eventUrl;
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 5000;
}
