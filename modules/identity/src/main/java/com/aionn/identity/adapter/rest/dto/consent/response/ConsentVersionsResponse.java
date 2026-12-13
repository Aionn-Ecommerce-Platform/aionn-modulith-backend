package com.aionn.identity.adapter.rest.dto.consent.response;

public record ConsentVersionsResponse(
        String termsVersion,
        String privacyVersion) {
}
