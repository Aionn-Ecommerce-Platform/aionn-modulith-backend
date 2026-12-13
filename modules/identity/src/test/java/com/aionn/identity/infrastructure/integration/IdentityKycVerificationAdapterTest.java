package com.aionn.identity.infrastructure.integration;

import com.aionn.identity.application.port.out.kyc.KycPersistencePort;
import com.aionn.identity.domain.model.KycProfile;
import com.aionn.identity.domain.valueobject.KycStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdentityKycVerificationAdapterTest {

    @Mock
    KycPersistencePort kycPersistencePort;

    @InjectMocks
    IdentityKycVerificationAdapter adapter;

    @Test
    void isApprovedReturnsTrueWhenAnyProfileIsApproved() {
        KycProfile approved = mock(KycProfile.class);
        when(approved.getStatus()).thenReturn(KycStatus.APPROVED);
        when(kycPersistencePort.findByUserIdOrderBySubmittedAtDesc("user-1"))
                .thenReturn(List.of(approved));

        assertThat(adapter.isApproved("user-1")).isTrue();
    }

    @Test
    void isApprovedReturnsFalseWhenNoProfileIsApproved() {
        KycProfile draft = mock(KycProfile.class);
        when(draft.getStatus()).thenReturn(KycStatus.DRAFT);
        when(kycPersistencePort.findByUserIdOrderBySubmittedAtDesc("user-1"))
                .thenReturn(List.of(draft));

        assertThat(adapter.isApproved("user-1")).isFalse();
    }

    @Test
    void isApprovedReturnsFalseForBlankUser() {
        assertThat(adapter.isApproved(" ")).isFalse();
    }
}
