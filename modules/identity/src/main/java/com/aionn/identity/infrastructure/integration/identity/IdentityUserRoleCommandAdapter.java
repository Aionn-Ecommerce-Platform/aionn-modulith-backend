package com.aionn.identity.infrastructure.integration.identity;

import com.aionn.contracts.port.identity.UserRoleCommandPort;
import com.aionn.identity.application.port.out.user.UserPersistencePort;
import com.aionn.identity.domain.exception.IdentityErrorCode;
import com.aionn.identity.domain.exception.IdentityException;
import com.aionn.identity.domain.model.IdentityUser;
import com.aionn.identity.domain.valueobject.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class IdentityUserRoleCommandAdapter implements UserRoleCommandPort {

    private final UserPersistencePort userPersistencePort;

    @Override
    @Transactional
    public void ensureRole(String userId, String role) {
        IdentityUser user = userPersistencePort.findById(userId)
                .orElseThrow(() -> new IdentityException(IdentityErrorCode.USER_NOT_FOUND));

        UserRole target = UserRole.valueOf(role.trim().toUpperCase(Locale.ROOT));
        Set<UserRole> roles = new HashSet<>(user.getRoles());
        if (roles.add(target)) {
            user.setRoles(roles);
            userPersistencePort.save(user);
        }
    }
}
