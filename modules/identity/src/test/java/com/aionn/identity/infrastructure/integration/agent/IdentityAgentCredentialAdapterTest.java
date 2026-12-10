package com.aionn.identity.infrastructure.integration.agent;

import com.aionn.contracts.port.identity.AgentCredentialPort;
import com.aionn.identity.application.port.out.agent.AgentPersistencePort;
import com.aionn.identity.domain.model.AgentIdentity;
import com.aionn.identity.domain.valueobject.AgentStatus;
import com.aionn.sharedkernel.util.Sha256Hasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdentityAgentCredentialAdapterTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC);
    private static final String API_KEY = "agent-secret";

    @Mock
    private AgentPersistencePort agentPersistencePort;

    private IdentityAgentCredentialAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new IdentityAgentCredentialAdapter(agentPersistencePort, CLOCK);
    }

    private static AgentIdentity agent(AgentStatus status, String permissions, Instant expiresAt) {
        return AgentIdentity.builder()
                .id("agent-1")
                .ownerId("buyer-1")
                .name("Test agent")
                .keyHash(Sha256Hasher.hexDigest(API_KEY))
                .permissions(permissions)
                .status(status)
                .expiresAt(expiresAt)
                .createdAt(CLOCK.instant())
                .updatedAt(CLOCK.instant())
                .build();
    }

    @Test
    void authenticatesActiveAgentAndParsesArrayPermissions() {
        when(agentPersistencePort.findByKeyHash(Sha256Hasher.hexDigest(API_KEY)))
                .thenReturn(Optional.of(agent(AgentStatus.ACTIVE,
                        "[\"READ_CART\",\"WRITE_CART\",\"PLACE_ORDERS\"]",
                        Instant.parse("2027-01-01T00:00:00Z"))));

        AgentCredentialPort.AgentCredential credential = adapter.authenticate(API_KEY).orElseThrow();

        assertThat(credential.agentId()).isEqualTo("agent-1");
        assertThat(credential.ownerId()).isEqualTo("buyer-1");
        assertThat(credential.permissions())
                .containsExactlyInAnyOrder("READ_CART", "WRITE_CART", "PLACE_ORDERS");
    }

    @Test
    void parsesLegacyDefaultScopeObject() {
        when(agentPersistencePort.findByKeyHash(Sha256Hasher.hexDigest(API_KEY)))
                .thenReturn(Optional.of(agent(AgentStatus.ACTIVE, "{\"scope\":\"basic\"}",
                        Instant.parse("2027-01-01T00:00:00Z"))));

        AgentCredentialPort.AgentCredential credential = adapter.authenticate(API_KEY).orElseThrow();

        assertThat(credential.permissions()).containsExactly("scope:basic");
    }

    @Test
    void rejectsSuspendedExpiredAndUnknownKeys() {
        when(agentPersistencePort.findByKeyHash(Sha256Hasher.hexDigest(API_KEY)))
                .thenReturn(Optional.of(agent(AgentStatus.SUSPENDED, "[]",
                        Instant.parse("2027-01-01T00:00:00Z"))));
        assertThat(adapter.authenticate(API_KEY)).isEmpty();

        when(agentPersistencePort.findByKeyHash(Sha256Hasher.hexDigest(API_KEY)))
                .thenReturn(Optional.of(agent(AgentStatus.ACTIVE, "[]", CLOCK.instant().minusSeconds(1))));
        assertThat(adapter.authenticate(API_KEY)).isEmpty();

        when(agentPersistencePort.findByKeyHash(Sha256Hasher.hexDigest("missing")))
                .thenReturn(Optional.empty());
        assertThat(adapter.authenticate("missing")).isEmpty();
        assertThat(adapter.authenticate(" ")).isEmpty();
    }
}
