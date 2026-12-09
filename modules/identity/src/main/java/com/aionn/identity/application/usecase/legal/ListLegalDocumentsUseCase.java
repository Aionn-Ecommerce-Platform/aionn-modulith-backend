package com.aionn.identity.application.usecase.legal;

import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;
import com.aionn.identity.application.mapper.LegalDocumentResultMapper;
import com.aionn.identity.application.port.in.legal.ListLegalDocumentsQueryPort;
import com.aionn.identity.application.service.LegalDocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListLegalDocumentsUseCase implements ListLegalDocumentsQueryPort {

    private final LegalDocumentService legalDocumentService;
    private final LegalDocumentResultMapper legalDocumentResultMapper;

    @Override
    public List<LegalDocumentResult> execute(String locale) {
        return legalDocumentResultMapper.toResults(legalDocumentService.list(locale));
    }
}
