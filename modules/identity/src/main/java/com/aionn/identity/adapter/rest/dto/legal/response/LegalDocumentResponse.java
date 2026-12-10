package com.aionn.identity.adapter.rest.dto.legal.response;

import java.time.Instant;
import java.util.List;

public record LegalDocumentResponse(
        String documentId,
        String documentType,
        String locale,
        String title,
        String intro,
        String version,
        List<LegalSectionResponse> sections,
        Instant updatedAt) {

    public record LegalSectionResponse(String title, String body) {
    }
}
