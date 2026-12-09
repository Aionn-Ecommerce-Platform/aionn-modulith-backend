package com.aionn.identity.adapter.rest.dto.legal.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateLegalDocumentRequest(
        @NotBlank @Size(max = 255) String title,
        @NotBlank String intro,
        @NotEmpty @Valid List<LegalSectionRequest> sections) {

    public record LegalSectionRequest(
            @NotBlank @Size(max = 255) String title,
            @NotBlank String body) {
    }
}
