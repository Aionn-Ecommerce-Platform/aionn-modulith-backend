package com.aionn.contracts.port.identity;

import java.util.List;


public interface SupportAgentQueryPort {

    List<SupportAgent> findActiveSupportAgents();

    record SupportAgent(String userId, String displayName, String avatarUrl) {
    }
}
