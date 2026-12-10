package com.aionn.identity.adapter.rest.controller;

import com.aionn.identity.adapter.rest.dto.legal.request.UpdateLegalDocumentRequest;
import com.aionn.identity.adapter.rest.dto.legal.response.LegalDocumentResponse;
import com.aionn.identity.adapter.rest.mapper.legal.LegalDocumentDtoMapper;
import com.aionn.identity.application.port.in.legal.GetLegalDocumentQueryPort;
import com.aionn.identity.application.port.in.legal.ListLegalDocumentsQueryPort;
import com.aionn.identity.application.port.in.legal.UpdateLegalDocumentInputPort;
import com.aionn.identity.domain.valueobject.LegalDocumentType;
import com.aionn.platform.web.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/legal-documents")
@RequiredArgsConstructor
@Tag(name = "Identity - Legal", description = "Terms of service and privacy policy content")
public class LegalDocumentController {

    private final GetLegalDocumentQueryPort getLegalDocumentQueryPort;
    private final ListLegalDocumentsQueryPort listLegalDocumentsQueryPort;
    private final UpdateLegalDocumentInputPort updateLegalDocumentInputPort;
    private final LegalDocumentDtoMapper legalDocumentDtoMapper;

    @GetMapping("/{type}")
    @Operation(summary = "Get a legal document", description = "Public content for terms of service or privacy policy")
    public ResponseEntity<ApiResponse<LegalDocumentResponse>> get(
            @PathVariable String type,
            @RequestParam(defaultValue = "vi") String locale) {
        return ResponseEntity.ok(ApiResponse.success(
                legalDocumentDtoMapper.toResponse(getLegalDocumentQueryPort.execute(
                        LegalDocumentType.fromSlug(type), locale)),
                "Legal document fetched"));
    }

    @GetMapping
    @Operation(summary = "List legal documents", description = "Public list of legal documents, optionally filtered by locale")
    public ResponseEntity<ApiResponse<List<LegalDocumentResponse>>> list(
            @RequestParam(required = false) String locale) {
        return ResponseEntity.ok(ApiResponse.success(
                legalDocumentDtoMapper.toResponses(listLegalDocumentsQueryPort.execute(locale)),
                "Legal documents fetched"));
    }

    @PutMapping("/{type}/{locale}")
    @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
    @Operation(summary = "Update a legal document", description = "Replace the content of a legal document and bump its version")
    public ResponseEntity<ApiResponse<LegalDocumentResponse>> update(
            @PathVariable String type,
            @PathVariable String locale,
            @Valid @RequestBody UpdateLegalDocumentRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                legalDocumentDtoMapper.toResponse(updateLegalDocumentInputPort.execute(
                        legalDocumentDtoMapper.toUpdateCommand(type, locale, request))),
                "Legal document updated"));
    }
}
