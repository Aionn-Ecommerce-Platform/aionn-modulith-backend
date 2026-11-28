package com.aionn.identity.application.dto.agent.result;

import java.time.Instant;

public record AgentIdentityResult(
                String agentId,
                String name,
                String apiKey,
                String permissions,
                String status,
                Instant expiryAt,
                Instant createdAt) {
}
