package com.aionn.identity.application.policy;

public interface KycPolicy {

    boolean isShuftiEnabled();

    boolean usesManagedProvider();
}
