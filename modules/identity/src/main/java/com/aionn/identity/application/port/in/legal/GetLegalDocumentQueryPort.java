package com.aionn.identity.application.port.in.legal;

import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;
import com.aionn.identity.domain.valueobject.LegalDocumentType;

public interface GetLegalDocumentQueryPort {

    LegalDocumentResult execute(LegalDocumentType type, String locale);
}
