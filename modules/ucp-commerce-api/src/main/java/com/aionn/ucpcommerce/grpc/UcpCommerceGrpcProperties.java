package com.aionn.ucpcommerce.grpc;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "ucp.grpc")
public class UcpCommerceGrpcProperties {

    private boolean enabled = false;
    private int port = 9091;
    private String bindAddress = "0.0.0.0";
    /** Optional explicit base URL; when blank the local servlet port is used. */
    private String httpBaseUrl = "";
    private int maxInboundMessageSizeBytes = 16 * 1024 * 1024;
    private int connectTimeoutMs = 5000;
    private int readTimeoutMs = 30000;
}
