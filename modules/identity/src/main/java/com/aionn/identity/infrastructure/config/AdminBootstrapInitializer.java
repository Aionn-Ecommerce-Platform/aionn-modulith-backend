package com.aionn.identity.infrastructure.config;

import com.aionn.identity.application.port.out.security.PasswordHasherPort;
import com.aionn.identity.application.port.out.user.UserPersistencePort;
import com.aionn.identity.domain.model.IdentityUser;
import com.aionn.identity.domain.valueobject.UserRole;
import com.aionn.identity.infrastructure.config.properties.BootstrapAdminProperties;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Optional;
import java.util.Set;

/**
 * Creates the first SYSTEM_ADMIN from environment secrets. This is intentionally
 * not a migration: credentials must not be stored in the migration history.
 */
@Slf4j
@Component
@Profile("prod")
@RequiredArgsConstructor
public class AdminBootstrapInitializer implements ApplicationRunner {

    private final UserPersistencePort userPersistencePort;
    private final PasswordHasherPort passwordHasherPort;
    private final BootstrapAdminProperties bootstrapAdmin;
    private final Clock clock;

    @Override
    public void run(ApplicationArguments args) {
        String email = bootstrapAdmin.email();
        String password = bootstrapAdmin.password();
        String username = bootstrapAdmin.username();
        String displayName = bootstrapAdmin.displayName();
        boolean hasEmail = email != null && !email.isBlank();
        boolean hasPassword = password != null && !password.isBlank();

        if (!hasEmail && !hasPassword) {
            log.warn("BOOTSTRAP_ADMIN_EMAIL/BOOTSTRAP_ADMIN_PASSWORD not set; skipping admin bootstrap");
            return;
        }
        if (!hasEmail || !hasPassword) {
            throw new IllegalStateException(
                    "BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD must be set together");
        }

        Optional<IdentityUser> existing = userPersistencePort.findByIdentity(email.trim())
                .or(() -> userPersistencePort.findByIdentity(username.trim()));

        if (existing.isPresent()) {
            IdentityUser user = existing.get();
            if (!user.getRoles().contains(UserRole.SYSTEM_ADMIN)) {
                user.addRole(UserRole.SYSTEM_ADMIN);
                userPersistencePort.save(user);
                log.info("Granted SYSTEM_ADMIN to existing bootstrap account {}", user.getUserId());
            } else {
                log.info("Bootstrap admin already present: {}", user.getUserId());
            }
            return;
        }

        IdentityUser user = IdentityUser.createNew(
                IdGenerator.ulid(),
                email.trim(),
                null,
                username.trim(),
                clock);
        user.updatePasswordHash(passwordHasherPort.hash(password));
        user.updateDisplayName(displayName);
        user.verifyEmail(clock);
        user.setRoles(Set.of(UserRole.SYSTEM_ADMIN));
        userPersistencePort.save(user);
        log.info("Created bootstrap SYSTEM_ADMIN account for {}", email.trim());
    }
}
