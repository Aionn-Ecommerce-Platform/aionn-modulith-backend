package com.aionn.identity.application.usecase.legal;

import com.aionn.identity.application.dto.legal.command.LegalDocumentCommands;
import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;
import com.aionn.identity.application.mapper.LegalDocumentResultMapper;
import com.aionn.identity.application.port.in.legal.UpdateLegalDocumentInputPort;
import com.aionn.identity.application.service.LegalDocumentService;
import com.aionn.identity.domain.model.LegalDocument;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UpdateLegalDocumentUseCase implements UpdateLegalDocumentInputPort {

    private final LegalDocumentService legalDocumentService;
    private final LegalDocumentResultMapper legalDocumentResultMapper;

    @Override
    public LegalDocumentResult execute(LegalDocumentCommands.Update command) {
        return legalDocumentResultMapper.toResult(legalDocumentService.update(
                command.type(),
                command.locale(),
                command.title(),
                command.intro(),
                command.sections().stream()
                        .map(section -> new LegalDocument.Section(section.title(), section.body()))
                        .toList()));
    }
}
