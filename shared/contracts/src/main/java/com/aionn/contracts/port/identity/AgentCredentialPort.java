package com.aionn.contracts.port.identity;

import java.util.Optional;
import java.util.Set;






public interface AgentCredentialPort {

    Optional<AgentCredential> authenticate(String apiKey);

    record AgentCredential(String agentId, String ownerId, Set<String> permissions) {

        public AgentCredential {
            permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
        }
    }
}
