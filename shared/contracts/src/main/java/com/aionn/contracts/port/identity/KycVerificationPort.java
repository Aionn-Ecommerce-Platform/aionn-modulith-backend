package com.aionn.contracts.port.identity;

public interface KycVerificationPort {

    boolean isApproved(String userId);
}
