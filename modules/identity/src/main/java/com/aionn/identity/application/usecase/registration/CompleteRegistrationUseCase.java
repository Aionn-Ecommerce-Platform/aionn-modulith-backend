package com.aionn.identity.application.usecase.registration;

import com.aionn.identity.application.port.in.registration.CompleteRegistrationInputPort;
import com.aionn.identity.application.dto.registration.result.CompleteRegistrationResult;
import com.aionn.identity.application.dto.registration.command.CompleteRegistrationCommand;
import com.aionn.identity.application.policy.ConsentPolicy;
import com.aionn.identity.application.service.ConsentService;
import com.aionn.identity.application.service.RegistrationService;
import com.aionn.identity.domain.exception.IdentityErrorCode;
import com.aionn.identity.domain.exception.IdentityException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CompleteRegistrationUseCase implements CompleteRegistrationInputPort {

    private final RegistrationService registrationService;
    private final ConsentService consentService;
    private final ConsentPolicy consentPolicy;

    @Override
    @Transactional
    public CompleteRegistrationResult execute(CompleteRegistrationCommand command) {
        if (!command.acceptedTerms()) {
            throw new IdentityException(IdentityErrorCode.CONSENT_REQUIRED);
        }
        var result = registrationService.complete(command);
        consentService.agreeTerms(result.userId(), consentPolicy.termsVersion(), command.ipAddress());
        consentService.agreePrivacy(result.userId(), consentPolicy.privacyVersion(), command.ipAddress());
        return result;
    }
}



