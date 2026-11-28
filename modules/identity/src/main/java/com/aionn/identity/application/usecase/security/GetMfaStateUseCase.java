package com.aionn.identity.application.usecase.security;

import com.aionn.identity.application.dto.security.result.MfaResult;
import com.aionn.identity.application.port.in.security.GetMfaStateQueryPort;
import com.aionn.identity.application.service.MfaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GetMfaStateUseCase implements GetMfaStateQueryPort {

    private final MfaService mfaService;

    @Override
    public MfaResult execute(String userId) {
        return mfaService.getState(userId);
    }
}
