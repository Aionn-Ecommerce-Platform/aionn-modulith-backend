package com.aionn.identity.application.service;

import com.aionn.identity.application.dto.admin.result.UserDetailResult;
import com.aionn.identity.application.dto.admin.result.UserListResult;
import com.aionn.identity.application.dto.common.PageResult;
import com.aionn.identity.application.mapper.AdminResultMapper;
import com.aionn.identity.application.port.out.admin.AdminUserPersistencePort;
import com.aionn.identity.application.port.out.auth.AuthSessionPersistencePort;
import com.aionn.identity.application.port.out.auth.RefreshTokenStorePort;
import com.aionn.identity.domain.exception.IdentityErrorCode;
import com.aionn.identity.domain.exception.IdentityException;
import com.aionn.identity.domain.model.IdentityUser;
import com.aionn.identity.domain.valueobject.UserRole;
import com.aionn.identity.domain.valueobject.UserStatus;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    private static final String USER_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAV";
    private static final String ADMIN_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAW";

    @Mock
    private AdminUserPersistencePort adminUserPersistencePort;
    @Mock
    private AuthSessionPersistencePort authSessionPersistencePort;
    @Mock
    private RefreshTokenStorePort refreshTokenStore;
    @Mock
    private AdminResultMapper adminResultMapper;

    private AdminUserService adminUserService;

    @BeforeEach
    void setUp() {
        adminUserService = new AdminUserService(adminUserPersistencePort,
                authSessionPersistencePort, refreshTokenStore, adminResultMapper);
    }

    @Test
    void updateRolesReplacesExistingRoleSet() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER, UserRole.MERCHANT));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));
        when(adminUserPersistencePort.save(any(IdentityUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Set<String> result = adminUserService.updateRoles(USER_ID, Set.of(UserRole.SYSTEM_ADMIN));

        assertThat(result).isEqualTo(Set.of("SYSTEM_ADMIN"));
        ArgumentCaptor<IdentityUser> captor = ArgumentCaptor.forClass(IdentityUser.class);
        verify(adminUserPersistencePort).save(captor.capture());
        assertThat(captor.getValue().getRoles()).isEqualTo(Set.of(UserRole.SYSTEM_ADMIN));
    }

    @Test
    void updateRolesRejectsEmptySet() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));

        var ex = assertThrows(IdentityException.class,
                () -> adminUserService.updateRoles(USER_ID, Set.of()));

        assertThat(ex.getErrorCode()).isEqualTo(IdentityErrorCode.INVALID_USER_ROLE.getCode());
    }

    @Test
    void updateRolesRejectsStaffCombinedWithCustomerRole() {
        when(adminUserPersistencePort.findById(USER_ID))
                .thenReturn(Optional.of(newUser(Set.of(UserRole.BUYER))));

        var ex = assertThrows(IdentityException.class,
                () -> adminUserService.updateRoles(USER_ID,
                        Set.of(UserRole.SYSTEM_ADMIN, UserRole.BUYER)));

        assertThat(ex.getErrorCode()).isEqualTo(IdentityErrorCode.INVALID_USER_ROLE.getCode());
        verify(adminUserPersistencePort, never()).save(any());
    }

    @Test
    void updateRolesRejectsBothStaffRoles() {
        when(adminUserPersistencePort.findById(USER_ID))
                .thenReturn(Optional.of(newUser(Set.of(UserRole.CS_ADMIN))));

        var ex = assertThrows(IdentityException.class,
                () -> adminUserService.updateRoles(USER_ID,
                        Set.of(UserRole.CS_ADMIN, UserRole.SYSTEM_ADMIN)));

        assertThat(ex.getErrorCode()).isEqualTo(IdentityErrorCode.INVALID_USER_ROLE.getCode());
        verify(adminUserPersistencePort, never()).save(any());
    }

    @Test
    void removeRolesFallsBackToBuyerWhenAllRemoved() {
        IdentityUser user = newUser(Set.of(UserRole.SYSTEM_ADMIN));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));
        when(adminUserPersistencePort.save(any(IdentityUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Set<String> result = adminUserService.removeRoles(USER_ID, Set.of(UserRole.SYSTEM_ADMIN));

        assertThat(result).isEqualTo(Set.of("BUYER"));
    }

    @Test
    void removeRolesKeepsRemainingRoles() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER, UserRole.SYSTEM_ADMIN));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));
        when(adminUserPersistencePort.save(any(IdentityUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Set<String> result = adminUserService.removeRoles(USER_ID, Set.of(UserRole.SYSTEM_ADMIN));

        assertThat(result).isEqualTo(Set.of("BUYER"));
    }

    @Test
    void updateStatusUpdatesUserStatusAndRevokesSessions() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));
        when(adminUserPersistencePort.save(any(IdentityUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(authSessionPersistencePort.findByUserId(USER_ID)).thenReturn(List.of());

        String status = adminUserService.updateStatus(ADMIN_ID, USER_ID, UserStatus.BANNED);

        assertThat(status).isEqualTo("BANNED");
        verify(authSessionPersistencePort).findByUserId(USER_ID);
    }

    @Test
    void updateStatusRejectsManualDeletion() {
        var ex = assertThrows(IdentityException.class,
                () -> adminUserService.updateStatus(ADMIN_ID, USER_ID, UserStatus.DELETED));

        assertThat(ex.getErrorCode()).isEqualTo(IdentityErrorCode.INVALID_USER_STATUS.getCode());
    }

    @Test
    void updateStatusRejectsNullStatus() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));

        var ex = assertThrows(IdentityException.class,
                () -> adminUserService.updateStatus(ADMIN_ID, USER_ID, null));

        assertThat(ex.getErrorCode()).isEqualTo(IdentityErrorCode.INVALID_USER_STATUS.getCode());
    }

    @Test
    void unlockAccountUnlocksLockedUser() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER));
        user.lockUntil(Instant.now().plus(Duration.ofMinutes(10)));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));

        adminUserService.unlockAccount(ADMIN_ID, USER_ID);

        ArgumentCaptor<IdentityUser> captor = ArgumentCaptor.forClass(IdentityUser.class);
        verify(adminUserPersistencePort).save(captor.capture());
        assertThat(captor.getValue().getLockedUntil()).isNull();
    }

    @Test
    void listUsersUsesOffsetPaginationAndDelegatesToPort() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER, UserRole.MERCHANT));
        PageResult<IdentityUser> page = new PageResult<>(List.of(user), 0, 10, 1L);
        when(adminUserPersistencePort.findUsersWithFilters(eq(UserStatus.ACTIVE), eq(UserRole.BUYER),
                isNull(), any(OffsetPagination.class))).thenReturn(page);
        UserListResult expected = new UserListResult(
                List.of(new UserListResult.UserSummary(USER_ID, "alice@example.com", "Alice", UserStatus.ACTIVE,
                        List.of(UserRole.BUYER, UserRole.MERCHANT))),
                0, 10, 1);
        when(adminResultMapper.toUserListResult(any(), eq(0), eq(10), eq(1))).thenReturn(expected);

        UserListResult result = adminUserService.listUsers(UserStatus.ACTIVE, UserRole.BUYER, null, 0, 10);

        assertThat(result).isEqualTo(expected);
    }

    @Test
    void getUserByIdDelegatesToMapper() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));
        UserDetailResult expected = new UserDetailResult(USER_ID, "alice@example.com",
                "+84912345678", "Alice", Set.of("BUYER"), "ACTIVE", null, null, null);
        when(adminResultMapper.toUserDetailResult(user)).thenReturn(expected);

        UserDetailResult result = adminUserService.getUserById(USER_ID);

        assertThat(result).isEqualTo(expected);
    }

    @Test
    void getUserByIdThrowsWhenMissing() {
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.empty());

        var ex = assertThrows(IdentityException.class, () -> adminUserService.getUserById(USER_ID));

        assertThat(ex.getErrorCode()).isEqualTo(IdentityErrorCode.USER_NOT_FOUND.getCode());
    }

    @Test
    void updateRolesRejectsMissingOrNullRoles() {
        when(adminUserPersistencePort.findById(USER_ID))
                .thenReturn(Optional.of(newUser(Set.of(UserRole.BUYER))));
        Set<UserRole> withNull = new java.util.HashSet<>();
        withNull.add(null);

        assertThat(assertThrows(IdentityException.class,
                () -> adminUserService.updateRoles(USER_ID, null)).getErrorCode())
                .isEqualTo(IdentityErrorCode.INVALID_USER_ROLE.getCode());
        assertThat(assertThrows(IdentityException.class,
                () -> adminUserService.updateRoles(USER_ID, Set.of())).getErrorCode())
                .isEqualTo(IdentityErrorCode.INVALID_USER_ROLE.getCode());
        assertThat(assertThrows(IdentityException.class,
                () -> adminUserService.updateRoles(USER_ID, withNull)).getErrorCode())
                .isEqualTo(IdentityErrorCode.INVALID_USER_ROLE.getCode());
    }

    @Test
    void updateStatusRejectsDeletedAccounts() {
        IdentityUser deleted = new IdentityUser(
                USER_ID, "alice@example.com", "+84912345678", "alice", "hash", "Alice", null,
                Set.of(UserRole.BUYER), UserStatus.DELETED, null, null, null, Instant.now());
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(deleted));

        assertThat(assertThrows(IdentityException.class,
                () -> adminUserService.updateStatus(ADMIN_ID, USER_ID, UserStatus.ACTIVE)).getErrorCode())
                .isEqualTo(IdentityErrorCode.INVALID_USER_STATUS.getCode());
    }

    @Test
    void updateStatusToActiveKeepsSessionsAlive() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));
        when(adminUserPersistencePort.save(any(IdentityUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        String status = adminUserService.updateStatus(ADMIN_ID, USER_ID, UserStatus.ACTIVE);

        assertThat(status).isEqualTo("ACTIVE");
        verify(authSessionPersistencePort, org.mockito.Mockito.never()).findByUserId(any());
    }

    @Test
    void updateStatusRevokesOnlyActiveSessions() {
        IdentityUser user = newUser(Set.of(UserRole.BUYER));
        com.aionn.identity.domain.model.AuthSession active = com.aionn.identity.domain.model.AuthSession
                .createNew("session-active", USER_ID, "ip", "ua", Instant.now().plus(Duration.ofDays(7)),
                        java.time.Clock.fixed(Instant.now(), java.time.ZoneOffset.UTC));
        com.aionn.identity.domain.model.AuthSession revoked = com.aionn.identity.domain.model.AuthSession
                .createNew("session-revoked", USER_ID, "ip", "ua", Instant.now().plus(Duration.ofDays(7)),
                        java.time.Clock.fixed(Instant.now(), java.time.ZoneOffset.UTC));
        revoked.revoke();
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(user));
        when(adminUserPersistencePort.save(any(IdentityUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(authSessionPersistencePort.findByUserId(USER_ID)).thenReturn(List.of(active, revoked));

        adminUserService.updateStatus(ADMIN_ID, USER_ID, UserStatus.BANNED);

        verify(refreshTokenStore, org.mockito.Mockito.never()).revokeBySessionId("session-revoked");
        verify(authSessionPersistencePort).saveAll(List.of(active, revoked));
    }

    @Test
    void csAdminCannotChangeStaffStatus() {
        IdentityUser target = newUser(USER_ID, Set.of(UserRole.CS_ADMIN));
        IdentityUser actor = newUser(ADMIN_ID, Set.of(UserRole.CS_ADMIN));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(target));
        when(adminUserPersistencePort.findById(ADMIN_ID)).thenReturn(Optional.of(actor));

        assertThat(assertThrows(IdentityException.class,
                () -> adminUserService.updateStatus(ADMIN_ID, USER_ID, UserStatus.BANNED))
                .getErrorCode())
                .isEqualTo(IdentityErrorCode.ACCESS_DENIED.getCode());
    }

    @Test
    void systemAdminCanChangeStaffStatus() {
        IdentityUser target = newUser(USER_ID, Set.of(UserRole.CS_ADMIN));
        IdentityUser actor = newUser(ADMIN_ID, Set.of(UserRole.SYSTEM_ADMIN));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(target));
        when(adminUserPersistencePort.findById(ADMIN_ID)).thenReturn(Optional.of(actor));
        when(adminUserPersistencePort.save(any(IdentityUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(authSessionPersistencePort.findByUserId(USER_ID)).thenReturn(List.of());

        assertThat(adminUserService.updateStatus(ADMIN_ID, USER_ID, UserStatus.SUSPENDED))
                .isEqualTo("SUSPENDED");
    }

    @Test
    void adminCannotChangeOwnStatus() {
        IdentityUser actor = newUser(ADMIN_ID, Set.of(UserRole.SYSTEM_ADMIN));
        when(adminUserPersistencePort.findById(ADMIN_ID)).thenReturn(Optional.of(actor));

        assertThat(assertThrows(IdentityException.class,
                () -> adminUserService.updateStatus(ADMIN_ID, ADMIN_ID, UserStatus.BANNED))
                .getErrorCode())
                .isEqualTo(IdentityErrorCode.ACCESS_DENIED.getCode());
    }

    @Test
    void csAdminCannotUnlockStaffAccount() {
        IdentityUser target = newUser(USER_ID, Set.of(UserRole.SYSTEM_ADMIN));
        IdentityUser actor = newUser(ADMIN_ID, Set.of(UserRole.CS_ADMIN));
        when(adminUserPersistencePort.findById(USER_ID)).thenReturn(Optional.of(target));
        when(adminUserPersistencePort.findById(ADMIN_ID)).thenReturn(Optional.of(actor));

        assertThat(assertThrows(IdentityException.class,
                () -> adminUserService.unlockAccount(ADMIN_ID, USER_ID)).getErrorCode())
                .isEqualTo(IdentityErrorCode.ACCESS_DENIED.getCode());
    }

    private IdentityUser newUser(Set<UserRole> roles) {
        return newUser(USER_ID, roles);
    }

    private IdentityUser newUser(String userId, Set<UserRole> roles) {
        return new IdentityUser(
                userId,
                "alice@example.com",
                "+84912345678",
                "alice",
                "hash",
                "Alice",
                null,
                roles,
                UserStatus.ACTIVE,
                null,
                null,
                null,
                Instant.now());
    }
}
