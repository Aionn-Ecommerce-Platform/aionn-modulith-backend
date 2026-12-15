package com.aionn.identity.infrastructure.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Credentials used once, on production boot, to create the first SYSTEM_ADMIN.
 */
@ConfigurationProperties(prefix = "bootstrap.admin")
public record BootstrapAdminProperties(
        @DefaultValue("") String email,
        @DefaultValue("") String password,
        @DefaultValue("sys_admin") String username,
        @DefaultValue("System Administrator") String displayName) {
}
