package com.aionn.identity.application.port.in.security;

import com.aionn.identity.application.dto.security.result.MfaResult;

public interface GetMfaStateQueryPort {
    MfaResult execute(String userId);
}
