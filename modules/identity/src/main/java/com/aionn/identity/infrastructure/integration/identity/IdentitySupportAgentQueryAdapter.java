package com.aionn.identity.infrastructure.integration.identity;

import com.aionn.contracts.port.identity.SupportAgentQueryPort;
import com.aionn.identity.domain.valueobject.UserRole;
import com.aionn.identity.domain.valueobject.UserStatus;
import com.aionn.identity.infrastructure.persistence.repository.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IdentitySupportAgentQueryAdapter implements SupportAgentQueryPort {

    private final UserRepository userRepository;

    @Override
    public List<SupportAgent> findActiveSupportAgents() {
        return userRepository.findActiveByRole(UserRole.CS_ADMIN, UserStatus.ACTIVE).stream()
                .map(user -> new SupportAgent(
                        user.getUserId(),
                        user.getDisplayName() != null && !user.getDisplayName().isBlank()
                                ? user.getDisplayName()
                                : "Aionn Support",
                        user.getAvatarUrl()))
                .toList();
    }
}
