package com.aionn.identity.infrastructure.persistence.adapter.legal;

import com.aionn.identity.application.port.out.legal.LegalDocumentPersistencePort;
import com.aionn.identity.domain.model.LegalDocument;
import com.aionn.identity.domain.valueobject.LegalDocumentType;
import com.aionn.identity.infrastructure.persistence.entity.LegalDocumentEntity;
import com.aionn.identity.infrastructure.persistence.repository.legal.LegalDocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class LegalDocumentPersistenceAdapter implements LegalDocumentPersistencePort {

    private final LegalDocumentRepository legalDocumentRepository;

    @Override
    public Optional<LegalDocument> find(LegalDocumentType type, String locale) {
        return legalDocumentRepository.findByDocumentTypeAndLocale(type.name(), locale)
                .map(LegalDocumentPersistenceAdapter::toDomain);
    }

    @Override
    public List<LegalDocument> findAll() {
        return legalDocumentRepository.findAllByOrderByDocumentTypeAscLocaleAsc().stream()
                .map(LegalDocumentPersistenceAdapter::toDomain)
                .toList();
    }

    @Override
    public LegalDocument save(LegalDocument document) {
        LegalDocumentEntity entity = legalDocumentRepository
                .findByDocumentTypeAndLocale(document.documentType().name(), document.locale())
                .orElseGet(() -> LegalDocumentEntity.builder()
                        .documentId(document.documentId())
                        .documentType(document.documentType().name())
                        .locale(document.locale())
                        .build());

        entity.setTitle(document.title());
        entity.setIntro(document.intro());
        entity.setVersion(document.version());
        entity.setSections(document.sections().stream()
                .map(section -> {
                    Map<String, String> value = new LinkedHashMap<>();
                    value.put("title", section.title());
                    value.put("body", section.body());
                    return value;
                })
                .toList());

        return toDomain(legalDocumentRepository.save(entity));
    }

    private static LegalDocument toDomain(LegalDocumentEntity entity) {
        List<LegalDocument.Section> sections = entity.getSections() == null
                ? List.of()
                : entity.getSections().stream()
                        .map(section -> new LegalDocument.Section(
                                section.get("title"), section.get("body")))
                        .toList();
        return new LegalDocument(
                entity.getDocumentId(),
                LegalDocumentType.fromSlug(entity.getDocumentType()),
                entity.getLocale(),
                entity.getTitle(),
                entity.getIntro(),
                entity.getVersion(),
                sections,
                entity.getUpdatedAt());
    }
}
