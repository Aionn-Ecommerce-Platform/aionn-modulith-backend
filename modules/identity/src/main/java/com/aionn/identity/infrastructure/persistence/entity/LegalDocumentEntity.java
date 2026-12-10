package com.aionn.identity.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Entity
@Table(
        name = "legal_documents",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_legal_documents_type_locale",
                columnNames = {"document_type", "locale"}),
        indexes = @Index(
                name = "idx_legal_documents_type_locale",
                columnList = "document_type, locale"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LegalDocumentEntity {

    @Id
    @Column(name = "document_id", length = 26, nullable = false)
    private String documentId;

    @Column(name = "document_type", length = 30, nullable = false)
    private String documentType;

    @Column(name = "locale", length = 5, nullable = false)
    private String locale;

    @Column(name = "title", length = 255, nullable = false)
    private String title;

    @Column(name = "intro", columnDefinition = "TEXT", nullable = false)
    private String intro;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sections", columnDefinition = "jsonb", nullable = false)
    private List<Map<String, String>> sections;

    @Column(name = "version", length = 20, nullable = false)
    private String version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
