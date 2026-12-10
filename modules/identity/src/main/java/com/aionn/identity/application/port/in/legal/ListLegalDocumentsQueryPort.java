package com.aionn.identity.application.port.in.legal;

import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;

import java.util.List;

public interface ListLegalDocumentsQueryPort {

    List<LegalDocumentResult> execute(String locale);
}
