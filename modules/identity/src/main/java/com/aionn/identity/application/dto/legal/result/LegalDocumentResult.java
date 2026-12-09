package com.aionn.identity.application.dto.legal.result;

import java.time.Instant;
import java.util.List;

public record LegalDocumentResult(
        String documentId,
        String documentType,
        String locale,
        String title,
        String intro,
        String version,
        List<SectionResult> sections,
        Instant updatedAt) {

    public record SectionResult(String title, String body) {
    }
}
