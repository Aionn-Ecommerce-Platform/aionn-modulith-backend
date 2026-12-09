package com.aionn.identity.application.usecase.kyc;

import com.aionn.identity.application.dto.kyc.command.ShuftiWebhookCommand;
import com.aionn.identity.application.port.in.kyc.HandleShuftiWebhookInputPort;
import com.aionn.identity.application.service.KycService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HandleShuftiWebhookUseCase implements HandleShuftiWebhookInputPort {

    private final KycService kycService;

    @Override
    @Transactional
    public void execute(ShuftiWebhookCommand command) {
        kycService.handleShuftiWebhook(command);
    }
}
