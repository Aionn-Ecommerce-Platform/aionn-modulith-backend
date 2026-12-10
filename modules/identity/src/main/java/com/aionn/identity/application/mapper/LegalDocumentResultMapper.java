package com.aionn.identity.application.mapper;

import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;
import com.aionn.identity.domain.model.LegalDocument;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface LegalDocumentResultMapper {

    @Mapping(target = "documentType", expression = "java(document.documentType().slug())")
    LegalDocumentResult toResult(LegalDocument document);

    List<LegalDocumentResult> toResults(List<LegalDocument> documents);
}
