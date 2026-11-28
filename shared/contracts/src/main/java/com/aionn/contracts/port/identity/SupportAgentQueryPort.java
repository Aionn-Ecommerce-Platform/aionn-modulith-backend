package com.aionn.contracts.port.identity;

import java.util.List;

/** Resolves the customer-support agents that should receive support conversations. */
public interface SupportAgentQueryPort {

    List<SupportAgent> findActiveSupportAgents();

    record SupportAgent(String userId, String displayName, String avatarUrl) {
    }
}
