package com.aionn.identity.application.service;

import com.aionn.identity.application.port.out.legal.LegalDocumentPersistencePort;
import com.aionn.identity.domain.exception.IdentityErrorCode;
import com.aionn.identity.domain.exception.IdentityException;
import com.aionn.identity.domain.model.LegalDocument;
import com.aionn.identity.domain.valueobject.LegalDocumentType;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional
public class LegalDocumentService {

    private final LegalDocumentPersistencePort legalDocumentPersistencePort;

    @Transactional(readOnly = true)
    public LegalDocument get(LegalDocumentType type, String locale) {
        String normalizedLocale = normalizeLocale(locale);
        return legalDocumentPersistencePort.find(type, normalizedLocale)
                .orElseThrow(() -> new IdentityException(
                        IdentityErrorCode.LEGAL_DOCUMENT_NOT_FOUND,
                        "Legal document not found: " + type.slug() + "/" + normalizedLocale));
    }

    @Transactional(readOnly = true)
    public List<LegalDocument> list(String locale) {
        String normalizedLocale = locale == null || locale.isBlank()
                ? null
                : normalizeLocale(locale);
        return legalDocumentPersistencePort.findAll().stream()
                .filter(document -> normalizedLocale == null
                        || normalizedLocale.equals(document.locale()))
                .toList();
    }

    public LegalDocument update(
            LegalDocumentType type,
            String locale,
            String title,
            String intro,
            List<LegalDocument.Section> sections) {

        String normalizedLocale = normalizeLocale(locale);
        validate(title, intro, sections);

        LegalDocument existing = legalDocumentPersistencePort.find(type, normalizedLocale)
                .orElse(null);
        String otherLocale = "vi".equals(normalizedLocale) ? "en" : "vi";
        LegalDocument counterpart = legalDocumentPersistencePort.find(type, otherLocale)
                .orElse(null);

        String version;
        if (existing == null) {
            version = counterpart == null ? "1.0" : counterpart.version();
        } else {
            version = nextVersion(highestVersion(existing.version(),
                    counterpart == null ? null : counterpart.version()));
        }

        LegalDocument document = new LegalDocument(
                existing == null ? IdGenerator.ulid() : existing.documentId(),
                type,
                normalizedLocale,
                title.trim(),
                intro.trim(),
                version,
                sections.stream()
                        .map(section -> new LegalDocument.Section(
                                section.title().trim(), section.body().trim()))
                        .toList(),
                existing == null ? null : existing.updatedAt());

        LegalDocument saved = legalDocumentPersistencePort.save(document);
        if (existing != null && counterpart != null) {
            legalDocumentPersistencePort.save(new LegalDocument(
                    counterpart.documentId(),
                    type,
                    otherLocale,
                    counterpart.title(),
                    counterpart.intro(),
                    version,
                    counterpart.sections(),
                    counterpart.updatedAt()));
        }
        return saved;
    }

    private static String highestVersion(String first, String second) {
        if (first == null || first.isBlank()) {
            return second;
        }
        if (second == null || second.isBlank()) {
            return first;
        }
        return compareVersions(first, second) >= 0 ? first : second;
    }

    private static int compareVersions(String first, String second) {
        String[] firstParts = first.split("\\.");
        String[] secondParts = second.split("\\.");
        int length = Math.max(firstParts.length, secondParts.length);
        try {
            for (int index = 0; index < length; index++) {
                int firstPart = index < firstParts.length
                        ? Integer.parseInt(firstParts[index])
                        : 0;
                int secondPart = index < secondParts.length
                        ? Integer.parseInt(secondParts[index])
                        : 0;
                if (firstPart != secondPart) {
                    return Integer.compare(firstPart, secondPart);
                }
            }
            return 0;
        } catch (NumberFormatException ex) {
            return first.compareTo(second);
        }
    }

    private static String nextVersion(String current) {
        if (current == null || current.isBlank()) {
            return "1.0";
        }
        String[] parts = current.split("\\.");
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            return major + "." + (minor + 1);
        } catch (NumberFormatException ex) {
            return current + ".1";
        }
    }

    private static String normalizeLocale(String locale) {
        if (locale == null || locale.isBlank()) {
            throw new IdentityException(IdentityErrorCode.INVALID_LEGAL_DOCUMENT,
                    "Locale is required");
        }
        String normalized = locale.trim().toLowerCase(Locale.ROOT);
        if (!normalized.equals("vi") && !normalized.equals("en")) {
            throw new IdentityException(IdentityErrorCode.INVALID_LEGAL_DOCUMENT,
                    "Unsupported locale: " + locale);
        }
        return normalized;
    }

    private static void validate(
            String title,
            String intro,
            List<LegalDocument.Section> sections) {
        if (isBlank(title) || isBlank(intro)) {
            throw new IdentityException(IdentityErrorCode.INVALID_LEGAL_DOCUMENT,
                    "Title and intro are required");
        }
        if (sections == null || sections.isEmpty()) {
            throw new IdentityException(IdentityErrorCode.INVALID_LEGAL_DOCUMENT,
                    "At least one section is required");
        }
        boolean invalidSection = sections.stream()
                .anyMatch(section -> section == null
                        || isBlank(section.title())
                        || isBlank(section.body()));
        if (invalidSection) {
            throw new IdentityException(IdentityErrorCode.INVALID_LEGAL_DOCUMENT,
                    "Every section needs a title and body");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
