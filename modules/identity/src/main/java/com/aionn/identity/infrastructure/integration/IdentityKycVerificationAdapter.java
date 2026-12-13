package com.aionn.identity.infrastructure.integration;

import com.aionn.contracts.port.identity.KycVerificationPort;
import com.aionn.identity.application.port.out.kyc.KycPersistencePort;
import com.aionn.identity.domain.valueobject.KycStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class IdentityKycVerificationAdapter implements KycVerificationPort {

    private final KycPersistencePort kycPersistencePort;

    @Override
    public boolean isApproved(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        return kycPersistencePort.findByUserIdOrderBySubmittedAtDesc(userId).stream()
                .anyMatch(profile -> profile.getStatus() == KycStatus.APPROVED);
    }
}
