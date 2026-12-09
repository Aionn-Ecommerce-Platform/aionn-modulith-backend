package com.aionn.identity.application.service;

import com.aionn.identity.application.policy.TokenConstants;

import com.aionn.identity.application.policy.AgentPolicy;
import com.aionn.identity.application.port.out.agent.AgentAuditPort;
import com.aionn.identity.application.port.out.agent.AgentPersistencePort;
import com.aionn.identity.domain.exception.IdentityErrorCode;
import com.aionn.identity.domain.exception.IdentityException;
import com.aionn.identity.domain.model.AgentIdentity;
import com.aionn.identity.domain.model.SecurityAudit;
import com.aionn.identity.domain.valueobject.AgentStatus;
import com.aionn.identity.domain.valueobject.SecurityAuditEventType;
import com.aionn.sharedkernel.util.IdGenerator;
import com.aionn.sharedkernel.util.Sha256Hasher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AgentService {

    private final AgentPersistencePort agentPersistencePort;
    private final AgentAuditPort agentAuditPort;
    private final AgentPolicy agentPolicy;
    private final Clock clock;

    private static final int AGENT_NAME_SUFFIX_LENGTH = 8;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public record Created(AgentIdentity agent, String apiKey) {
    }

    public Created create(String ownerUserId, String name) {
        log.info("Creating agent for owner: {}", ownerUserId);
        byte[] keyBytes = new byte[TokenConstants.AGENT_KEY_BYTES];
        SECURE_RANDOM.nextBytes(keyBytes);
        String apiKey = Base64.getEncoder().encodeToString(keyBytes);
        String keyHash = Sha256Hasher.hexDigest(apiKey);

        String resolvedName = (name == null || name.isBlank())
                ? "Agent-" + IdGenerator.ulid().substring(0, AGENT_NAME_SUFFIX_LENGTH)
                : name.trim();

        Instant now = nowUtc();
        AgentIdentity agentIdentity = AgentIdentity.builder()
                .id(IdGenerator.ulid())
                .ownerId(ownerUserId)
                .name(resolvedName)
                .keyHash(keyHash)
                .permissions("{\"scope\":\"basic\"}")
                .status(AgentStatus.ACTIVE)
                .expiresAt(now.atZone(ZoneOffset.UTC).plusYears(agentPolicy.keyExpiryYears()).toInstant())
                .createdAt(now)
                .updatedAt(now)
                .build();

        AgentIdentity saved = agentPersistencePort.save(agentIdentity);
        log.info("Agent created successfully: {}", saved.getId());
        return new Created(saved, apiKey);
    }

    public AgentIdentity updatePermissions(String ownerUserId, String agentId, String permissionsJson) {
        log.info("Updating permissions for agent: {} owned by: {}", agentId, ownerUserId);
        AgentIdentity agentIdentity = getOwnedAgent(ownerUserId, agentId);
        if (!hasAtLeastOnePermission(permissionsJson)) {
            throw new IdentityException(IdentityErrorCode.AGENT_PERMISSION_REQUIRED,
                    IdentityErrorCode.AGENT_PERMISSION_REQUIRED.getDefaultMessage());
        }
        agentIdentity.updatePermissions(permissionsJson, clock);
        AgentIdentity updated = agentPersistencePort.update(agentIdentity);
        log.info("Agent permissions updated successfully: {}", agentId);
        return updated;
    }

    public AgentIdentity suspend(String ownerUserId, String agentId) {
        log.info("Suspending agent: {} owned by: {}", agentId, ownerUserId);
        AgentIdentity agentIdentity = getOwnedAgent(ownerUserId, agentId);
        agentIdentity.suspend(clock);
        AgentIdentity suspended = agentPersistencePort.update(agentIdentity);
        SecurityAudit audit = SecurityAudit.builder()
                .id(IdGenerator.ulid())
                .userId(ownerUserId)
                .eventType(SecurityAuditEventType.AGENT_SUSPENDED)
                .description("Agent suspended: " + agentId)
                .deviceId(agentId)
                .timestamp(nowUtc())
                .build();
        agentAuditPort.save(audit);

        log.info("Agent suspended successfully: {}", agentId);
        return suspended;
    }

    public AgentIdentity resume(String ownerUserId, String agentId) {
        log.info("Resuming agent: {} owned by: {}", agentId, ownerUserId);
        AgentIdentity agentIdentity = getOwnedAgent(ownerUserId, agentId);
        agentIdentity.activate(clock);
        AgentIdentity resumed = agentPersistencePort.update(agentIdentity);
        SecurityAudit audit = SecurityAudit.builder()
                .id(IdGenerator.ulid())
                .userId(ownerUserId)
                .eventType(SecurityAuditEventType.AGENT_ACTIVATED)
                .description("Agent resumed: " + agentId)
                .deviceId(agentId)
                .timestamp(nowUtc())
                .build();
        agentAuditPort.save(audit);

        log.info("Agent resumed successfully: {}", agentId);
        return resumed;
    }

    @Transactional(readOnly = true)
    public List<SecurityAudit> getAgentAuditLogs(String ownerUserId, String agentId) {
        log.debug("Retrieving audit logs for agent: {} owned by: {}", agentId, ownerUserId);
        getOwnedAgent(ownerUserId, agentId);
        return agentAuditPort.findByAgentId(agentId, agentPolicy.auditLogLimit());
    }

    @Transactional(readOnly = true)
    public List<AgentIdentity> listMy(String ownerUserId) {
        log.debug("Listing agents for owner: {}", ownerUserId);
        return agentPersistencePort.findByOwnerId(ownerUserId);
    }

    @Transactional(readOnly = true)
    public AgentIdentity get(String ownerUserId, String agentId) {
        log.debug("Getting agent: {} for owner: {}", agentId, ownerUserId);
        return getOwnedAgent(ownerUserId, agentId);
    }

    public void revoke(String ownerUserId, String agentId) {
        log.info("Revoking agent: {} owned by: {}", agentId, ownerUserId);
        AgentIdentity agentIdentity = getOwnedAgent(ownerUserId, agentId);
        agentPersistencePort.deleteByIdAndOwnerId(agentIdentity.getId(), ownerUserId);
        log.info("Agent revoked successfully: {}", agentId);
    }

    private boolean hasAtLeastOnePermission(String permissionsJson) {
        if (permissionsJson == null || permissionsJson.isBlank()) {
            return false;
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(permissionsJson);
            if (root.isArray()) {
                for (JsonNode node : root) {
                    if (node.isTextual() && !node.asText().isBlank()) {
                        return true;
                    }
                }
                return false;
            }
            if (root.isObject()) {
                for (var entry : root.properties()) {
                    JsonNode value = entry.getValue();
                    if (value.isBoolean() && value.asBoolean()) {
                        return true;
                    }
                    if (value.isTextual() && !value.asText().isBlank()) {
                        return true;
                    }
                    if (value.isArray()) {
                        for (JsonNode item : value) {
                            if (item.isTextual() && !item.asText().isBlank()) {
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Invalid JSON is rejected by request validation; treat it as empty.
        }
        return false;
    }

    private AgentIdentity getOwnedAgent(String ownerUserId, String agentId) {
        return agentPersistencePort.findByIdAndOwnerId(agentId, ownerUserId)
                .orElseThrow(() -> new IdentityException(IdentityErrorCode.AGENT_NOT_FOUND, "Agent not found"));
    }

    private Instant nowUtc() {
        return clock.instant();
    }
}
