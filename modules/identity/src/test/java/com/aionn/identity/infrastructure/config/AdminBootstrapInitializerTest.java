package com.aionn.identity.infrastructure.config;

import com.aionn.identity.application.port.out.security.PasswordHasherPort;
import com.aionn.identity.application.port.out.user.UserPersistencePort;
import com.aionn.identity.domain.model.IdentityUser;
import com.aionn.identity.domain.valueobject.UserRole;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminBootstrapInitializerTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void createsSystemAdminWithHashedPasswordWhenMissing() {
        UserPersistencePort users = mock(UserPersistencePort.class);
        PasswordHasherPort hasher = mock(PasswordHasherPort.class);
        when(hasher.hash("secret-password")).thenReturn("hashed");
        when(users.findByIdentity("admin@example.test")).thenReturn(Optional.empty());
        when(users.findByIdentity("sys_admin")).thenReturn(Optional.empty());

        AdminBootstrapInitializer initializer = new AdminBootstrapInitializer(users, hasher, CLOCK);
        ReflectionTestUtils.setField(initializer, "email", "admin@example.test");
        ReflectionTestUtils.setField(initializer, "password", "secret-password");
        ReflectionTestUtils.setField(initializer, "username", "sys_admin");
        ReflectionTestUtils.setField(initializer, "displayName", "System Administrator");

        initializer.run(null);

        ArgumentCaptor<IdentityUser> captor = ArgumentCaptor.forClass(IdentityUser.class);
        verify(users).save(captor.capture());
        IdentityUser saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("admin@example.test");
        assertThat(saved.getPasswordHash()).isEqualTo("hashed");
        assertThat(saved.getRoles()).containsExactly(UserRole.SYSTEM_ADMIN);
        assertThat(saved.getEmailVerifiedAt()).isNotNull();
    }

    @Test
    void grantsSystemAdminToExistingUserWithoutResettingPassword() {
        UserPersistencePort users = mock(UserPersistencePort.class);
        PasswordHasherPort hasher = mock(PasswordHasherPort.class);
        IdentityUser existing = IdentityUser.createNew(
                "user-1", "admin@example.test", null, "sys_admin", CLOCK);
        existing.updatePasswordHash("existing-hash");
        when(users.findByIdentity("admin@example.test")).thenReturn(Optional.of(existing));

        AdminBootstrapInitializer initializer = new AdminBootstrapInitializer(users, hasher, CLOCK);
        ReflectionTestUtils.setField(initializer, "email", "admin@example.test");
        ReflectionTestUtils.setField(initializer, "password", "secret-password");
        ReflectionTestUtils.setField(initializer, "username", "sys_admin");
        ReflectionTestUtils.setField(initializer, "displayName", "System Administrator");

        initializer.run(null);

        assertThat(existing.getRoles()).contains(UserRole.SYSTEM_ADMIN);
        assertThat(existing.getPasswordHash()).isEqualTo("existing-hash");
        verify(users).save(existing);
    }
}
