package com.aionn.identity.infrastructure.persistence.repository.legal;

import com.aionn.identity.infrastructure.persistence.entity.LegalDocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LegalDocumentRepository extends JpaRepository<LegalDocumentEntity, String> {

    Optional<LegalDocumentEntity> findByDocumentTypeAndLocale(String documentType, String locale);

    List<LegalDocumentEntity> findAllByOrderByDocumentTypeAscLocaleAsc();
}
