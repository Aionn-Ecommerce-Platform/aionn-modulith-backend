package com.aionn.identity.domain.model;

import com.aionn.identity.domain.valueobject.LegalDocumentType;

import java.time.Instant;
import java.util.List;

public record LegalDocument(
        String documentId,
        LegalDocumentType documentType,
        String locale,
        String title,
        String intro,
        String version,
        List<Section> sections,
        Instant updatedAt) {

    public record Section(String title, String body) {
    }
}
