package com.aionn.identity.application.port.out.legal;

import com.aionn.identity.domain.model.LegalDocument;
import com.aionn.identity.domain.valueobject.LegalDocumentType;

import java.util.List;
import java.util.Optional;

public interface LegalDocumentPersistencePort {

    Optional<LegalDocument> find(LegalDocumentType type, String locale);

    List<LegalDocument> findAll();

    LegalDocument save(LegalDocument document);
}
