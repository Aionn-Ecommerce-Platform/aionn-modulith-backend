package com.aionn.identity.infrastructure.integration.identity;

import com.aionn.contracts.port.identity.UserRoleQueryPort;
import com.aionn.identity.infrastructure.persistence.repository.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Exposes the identity module's role assignments to other modules read-only. */
@Component
@RequiredArgsConstructor
public class IdentityUserRoleQueryAdapter implements UserRoleQueryPort {

    private final UserRepository userRepository;

    @Override
    public boolean hasRole(String userId, String role) {
        if (userId == null || role == null || role.isBlank()) {
            return false;
        }
        String normalized = role.startsWith("ROLE_") ? role.substring("ROLE_".length()) : role;
        return userRepository.findById(userId)
                .map(user -> user.getRoles().stream()
                        .anyMatch(assigned -> assigned.name().equals(normalized)))
                .orElse(false);
    }
}
