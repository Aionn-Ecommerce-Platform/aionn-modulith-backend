package com.aionn.identity.infrastructure.integration.agent;

import com.aionn.contracts.port.identity.AgentCredentialPort;
import com.aionn.identity.application.port.out.agent.AgentPersistencePort;
import com.aionn.identity.domain.model.AgentIdentity;
import com.aionn.sharedkernel.util.Sha256Hasher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/** Resolves UCP/agent API keys against the durable agent identity records. */
@Component
@RequiredArgsConstructor
public class IdentityAgentCredentialAdapter implements AgentCredentialPort {

    private final AgentPersistencePort agentPersistencePort;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Optional<AgentCredential> authenticate(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return Optional.empty();
        }
        AgentIdentity agent = agentPersistencePort.findByKeyHash(Sha256Hasher.hexDigest(apiKey)).orElse(null);
        if (agent == null || !agent.isActive() || agent.isExpired(clock)) {
            return Optional.empty();
        }
        return Optional.of(new AgentCredential(
                agent.getId(), agent.getOwnerId(), parsePermissions(agent.getPermissions())));
    }

    private Set<String> parsePermissions(String permissionsJson) {
        if (permissionsJson == null || permissionsJson.isBlank()) {
            return Set.of();
        }
        try {
            JsonNode root = objectMapper.readTree(permissionsJson);
            Set<String> permissions = new LinkedHashSet<>();
            if (root.isArray()) {
                root.forEach(node -> {
                    if (node.isTextual() && !node.asText().isBlank()) {
                        permissions.add(node.asText());
                    }
                });
            } else if (root.isObject()) {
                root.properties().forEach(entry -> {
                    JsonNode value = entry.getValue();
                    if (value.isBoolean()) {
                        if (value.asBoolean()) {
                            permissions.add(entry.getKey());
                        }
                    } else if (value.isTextual() && !value.asText().isBlank()) {
                        permissions.add(entry.getKey() + ":" + value.asText());
                    } else if (value.isArray()) {
                        value.forEach(item -> {
                            if (item.isTextual() && !item.asText().isBlank()) {
                                permissions.add(item.asText());
                            }
                        });
                    }
                });
            }
            return permissions;
        } catch (Exception ignored) {
            return Set.of();
        }
    }
}
