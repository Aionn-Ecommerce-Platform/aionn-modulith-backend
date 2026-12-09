package com.aionn.identity.application.port.in.kyc;

import com.aionn.identity.application.dto.kyc.command.ShuftiWebhookCommand;

public interface HandleShuftiWebhookInputPort {

    void execute(ShuftiWebhookCommand command);
}
