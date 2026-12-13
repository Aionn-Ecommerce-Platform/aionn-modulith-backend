package com.aionn.identity.infrastructure.config;

import com.aionn.identity.infrastructure.config.properties.AccountManagementProperties;
import com.aionn.identity.infrastructure.config.properties.AddressProperties;
import com.aionn.identity.infrastructure.config.properties.AgentProperties;
import com.aionn.identity.infrastructure.config.properties.AuthCookieProperties;
import com.aionn.identity.infrastructure.config.properties.AuthProperties;
import com.aionn.identity.infrastructure.config.properties.AuthSessionProperties;
import com.aionn.identity.infrastructure.config.properties.BootstrapAdminProperties;
import com.aionn.identity.infrastructure.config.properties.CloudinaryProperties;
import com.aionn.identity.infrastructure.config.properties.ConsentProperties;
import com.aionn.identity.infrastructure.config.properties.DataExportProperties;
import com.aionn.identity.infrastructure.config.properties.GeographyCacheProperties;
import com.aionn.identity.infrastructure.config.properties.IdentityMediaProperties;
import com.aionn.identity.infrastructure.config.properties.JwtProperties;
import com.aionn.identity.infrastructure.config.properties.KycProperties;
import com.aionn.identity.infrastructure.config.properties.MfaProperties;
import com.aionn.identity.infrastructure.config.properties.RegistrationProperties;
import com.aionn.identity.infrastructure.config.properties.SocialAuthProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({
                AccountManagementProperties.class,
                AddressProperties.class,
                AgentProperties.class,
                AuthCookieProperties.class,
                AuthProperties.class,
                AuthSessionProperties.class,
                BootstrapAdminProperties.class,
                CloudinaryProperties.class,
                ConsentProperties.class,
                DataExportProperties.class,
                GeographyCacheProperties.class,
                IdentityMediaProperties.class,
                JwtProperties.class,
                KycProperties.class,
                MfaProperties.class,
                RegistrationProperties.class,
                SocialAuthProperties.class
})
public class IdentityPropertiesConfig {
}
