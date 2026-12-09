package com.aionn.identity.adapter.rest.mapper.legal;

import com.aionn.identity.adapter.rest.dto.legal.request.UpdateLegalDocumentRequest;
import com.aionn.identity.adapter.rest.dto.legal.response.LegalDocumentResponse;
import com.aionn.identity.application.dto.legal.command.LegalDocumentCommands;
import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;
import com.aionn.identity.domain.valueobject.LegalDocumentType;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface LegalDocumentDtoMapper {

    LegalDocumentResponse toResponse(LegalDocumentResult result);

    List<LegalDocumentResponse> toResponses(List<LegalDocumentResult> results);

    default LegalDocumentCommands.Update toUpdateCommand(
            String type,
            String locale,
            UpdateLegalDocumentRequest request) {
        return new LegalDocumentCommands.Update(
                LegalDocumentType.fromSlug(type),
                locale,
                request.title(),
                request.intro(),
                request.sections().stream()
                        .map(section -> new LegalDocumentCommands.Update.Section(
                                section.title(), section.body()))
                        .toList());
    }
}
