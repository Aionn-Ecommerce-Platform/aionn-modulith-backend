package com.aionn.config;

import com.aionn.identity.application.policy.TokenConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;

@Component
@Profile("prod")
public class ProductionProviderConfigurationValidator {

    private final Environment environment;

    /**
     * Shared demo environments also serve the storefront from localhost while
     * developers test the deployed API, so local origins are allowed only when
     * this explicit opt-in is set.
     */
    @Value("${aionn.demo.allow-local-origins:false}")
    private boolean allowLocalOrigins;

    public ProductionProviderConfigurationValidator(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void validate() {
        List<String> errors = new ArrayList<>();

        requireMinimumLength(errors, "IDENTITY_JWT_SECRET", "identity.jwt.secret",
                TokenConstants.JWT_SECRET_MIN_LENGTH);
        requireRemoteProvider(errors, "identity.registration.captcha.provider", "google",
                "CAPTCHA_GOOGLE_SECRET_KEY", "identity.registration.captcha.google-secret-key");
        requireRemoteProvider(errors, "identity.auth.social.google.provider", "remote",
                "IDENTITY_AUTH_GOOGLE_CLIENT_ID", "identity.auth.social.google.client-id");

        if (is("identity.kyc.provider", "shufti")) {
            require(errors, "IDENTITY_KYC_SHUFTI_CLIENT_ID", "identity.kyc.shufti.client-id");
            require(errors, "IDENTITY_KYC_SHUFTI_SECRET_KEY", "identity.kyc.shufti.secret-key");
            require(errors, "IDENTITY_KYC_SHUFTI_CALLBACK_URL", "identity.kyc.shufti.callback-url");
        }

        if (enabled("payment.provider.stripe.enabled", true)) {
            require(errors, "STRIPE_API_KEY", "payment.provider.stripe.api-key");
            require(errors, "STRIPE_WEBHOOK_SECRET", "payment.provider.stripe.webhook-secret");
        }
        if (enabled("payment.provider.vnpay.enabled", true)) {
            require(errors, "VNPAY_TMN_CODE", "payment.provider.vnpay.tmn-code");
            require(errors, "VNPAY_HASH_SECRET", "payment.provider.vnpay.hash-secret");
            require(errors, "VNPAY_RETURN_URL", "payment.provider.vnpay.return-url");
        }

        require(errors, "GHN_API_TOKEN", "shipping.carrier.ghn.token");
        require(errors, "GHN_SHOP_ID", "shipping.carrier.ghn.shop-id");
        require(errors, "GHN_WEBHOOK_SECRET", "shipping.carrier.ghn.webhook-secret");
        if (channelEnabled("email")) {
            rejectLoggingProvider(errors, "notification.email.provider");
        }
        if (channelEnabled("sms")) {
            rejectLoggingProvider(errors, "notification.sms.provider");
        }
        if (channelEnabled("push")) {
            rejectLoggingProvider(errors, "notification.push.provider");
        }

        if (usesCloudinary()) {
            require(errors, "CLOUDINARY_CLOUD_NAME", "cloudinary.cloud-name");
            require(errors, "CLOUDINARY_API_KEY", "cloudinary.api-key");
            require(errors, "CLOUDINARY_API_SECRET", "cloudinary.api-secret");
        }

        rejectLocalhost(errors, "payment.invoice.base-url");
        rejectLocalhost(errors, "payment.provider.vnpay.return-url");
        rejectLocalhost(errors, "payment.provider.vnpay.frontend-return-url");
        if (!allowLocalOrigins) {
            rejectLocalhost(errors, "chat.websocket.allowed-origins");
        }
        require(errors, "SECURITY_CORS_ALLOWED_ORIGINS", "security.cors.allowed-origins");
        if (!allowLocalOrigins) {
            rejectLocalhost(errors, "security.cors.allowed-origins");
        }

        if ("opensearch".equalsIgnoreCase(environment.getProperty("catalog.search.provider", "opensearch"))) {
            require(errors, "CATALOG_SEARCH_OPENSEARCH_HOST", "catalog.search.opensearch.host");
            rejectLocalhost(errors, "catalog.search.opensearch.host");
        }

        if (!errors.isEmpty()) {
            throw new IllegalStateException("Invalid production provider configuration: " + String.join("; ", errors));
        }
    }

    private void requireRemoteProvider(List<String> errors, String providerKey, String provider,
            String envName, String credentialKey) {
        if (is(providerKey, provider)) {
            require(errors, envName, credentialKey);
        }
    }

    private void require(List<String> errors, String envName, String key) {
        if (blank(environment.getProperty(key))) {
            errors.add(envName + " is required");
        }
    }

    private void requireMinimumLength(List<String> errors, String envName, String key, int minimumLength) {
        String value = environment.getProperty(key);
        if (blank(value)) {
            errors.add(envName + " is required");
        } else if (value.length() < minimumLength) {
            errors.add(envName + " must be at least " + minimumLength + " characters");
        }
    }

    private void rejectLoggingProvider(List<String> errors, String key) {
        String provider = environment.getProperty(key, "logging");
        if ("logging".equalsIgnoreCase(provider) || "noop".equalsIgnoreCase(provider)) {
            errors.add(key + " must use a real provider");
        }
    }

    private boolean channelEnabled(String channel) {
        return environment.getProperty(
                "notification.channels." + channel + ".enabled", Boolean.class, true);
    }

    private void rejectLocalhost(List<String> errors, String key) {
        String value = environment.getProperty(key);
        if (value != null && (value.contains("localhost") || value.contains("127.0.0.1"))) {
            errors.add(key + " must not target localhost");
        }
    }

    private boolean usesCloudinary() {
        return is("identity.media.provider", "cloudinary")
                || is("catalog.media.provider", "cloudinary")
                || is("promotion.media.provider", "cloudinary")
                || is("chat.media.provider", "cloudinary");
    }

    private boolean enabled(String key, boolean defaultValue) {
        return environment.getProperty(key, Boolean.class, defaultValue);
    }

    private boolean is(String key, String expected) {
        return expected.equalsIgnoreCase(environment.getProperty(key, ""));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
