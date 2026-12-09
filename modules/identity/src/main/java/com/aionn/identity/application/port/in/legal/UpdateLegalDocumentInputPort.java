package com.aionn.identity.application.port.in.legal;

import com.aionn.identity.application.dto.legal.command.LegalDocumentCommands;
import com.aionn.identity.application.dto.legal.result.LegalDocumentResult;

public interface UpdateLegalDocumentInputPort {

    LegalDocumentResult execute(LegalDocumentCommands.Update command);
}
