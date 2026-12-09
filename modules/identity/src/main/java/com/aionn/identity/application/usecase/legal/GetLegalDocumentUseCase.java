package com.aionn.identity.application.usecase.legal;

import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;
import com.aionn.identity.application.mapper.LegalDocumentResultMapper;
import com.aionn.identity.application.port.in.legal.GetLegalDocumentQueryPort;
import com.aionn.identity.application.service.LegalDocumentService;
import com.aionn.identity.domain.valueobject.LegalDocumentType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GetLegalDocumentUseCase implements GetLegalDocumentQueryPort {

    private final LegalDocumentService legalDocumentService;
    private final LegalDocumentResultMapper legalDocumentResultMapper;

    @Override
    public LegalDocumentResult execute(LegalDocumentType type, String locale) {
        return legalDocumentResultMapper.toResult(legalDocumentService.get(type, locale));
    }
}
