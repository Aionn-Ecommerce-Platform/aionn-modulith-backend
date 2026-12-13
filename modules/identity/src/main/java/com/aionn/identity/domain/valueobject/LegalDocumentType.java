package com.aionn.identity.domain.valueobject;

import com.aionn.identity.domain.exception.IdentityErrorCode;
import com.aionn.identity.domain.exception.IdentityException;

import java.util.Locale;

public enum LegalDocumentType {
    TERMS_OF_SERVICE("terms"),
    PRIVACY_POLICY("privacy"),
    SELLER_TERMS("seller-terms"),
    RETURNS_POLICY("returns-policy");

    private final String slug;

    LegalDocumentType(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static LegalDocumentType fromSlug(String value) {
        if (value == null || value.isBlank()) {
            throw invalid();
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        return switch (normalized) {
            case "terms", "terms_of_service" -> TERMS_OF_SERVICE;
            case "privacy", "privacy_policy" -> PRIVACY_POLICY;
            case "seller_terms", "seller-terms", "seller" -> SELLER_TERMS;
            case "returns_policy", "returns-policy", "returns", "return_policy" -> RETURNS_POLICY;
            default -> throw invalid();
        };
    }

    private static IdentityException invalid() {
        return new IdentityException(IdentityErrorCode.INVALID_LEGAL_DOCUMENT,
                "Unsupported legal document type");
    }
}
