package com.aionn.identity.adapter.rest.controller;

import com.aionn.identity.application.policy.AdminValidationConstants;

import com.aionn.identity.adapter.rest.dto.admin.request.UpdateRolesRequest;
import com.aionn.identity.adapter.rest.dto.admin.request.UpdateUserStatusRequest;
import com.aionn.identity.adapter.rest.dto.admin.response.UserDetailResponse;
import com.aionn.identity.adapter.rest.dto.admin.response.UserRolesResponse;
import com.aionn.identity.adapter.rest.dto.admin.response.UserStatusResponse;
import com.aionn.identity.adapter.rest.dto.admin.response.UserAnalyticsResponse;
import com.aionn.identity.adapter.rest.dto.admin.response.UserSummaryResponse;
import com.aionn.identity.adapter.rest.dto.security.request.UnlockAccountRequest;
import com.aionn.identity.adapter.rest.mapper.admin.AdminUserDtoMapper;
import com.aionn.identity.adapter.rest.mapper.security.SecurityDtoMapper;
import com.aionn.identity.application.port.in.admin.*;
import com.aionn.identity.application.port.in.security.UnlockAccountInputPort;
import com.aionn.identity.domain.valueobject.UserRole;
import com.aionn.identity.domain.valueobject.UserStatus;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.response.PageMetadata;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
@Tag(name = "Identity - Admin User", description = "Identity module: admin endpoints for user role and status management")
public class AdminUserController {

	private final ListUsersQueryPort listUsersQueryPort;
	private final GetUserByIdQueryPort getUserByIdQueryPort;
	private final UpdateUserRolesInputPort updateUserRolesInputPort;
	private final RemoveUserRolesInputPort removeUserRolesInputPort;
	private final UpdateUserStatusInputPort updateUserStatusInputPort;
	private final UnlockAccountInputPort unlockAccountInputPort;
	private final GetUserAnalyticsQueryPort getUserAnalyticsQueryPort;
	private final AdminUserDtoMapper adminUserDtoMapper;
	private final SecurityDtoMapper securityDtoMapper;

	@GetMapping("/analytics")
	@PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
	@Operation(summary = "User signup + role/status analytics (sysadmin/csadmin)")
	public ResponseEntity<ApiResponse<UserAnalyticsResponse>> analytics(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		var result = getUserAnalyticsQueryPort.execute(from, to);
		return ResponseEntity.ok(ApiResponse.success(
				adminUserDtoMapper.toUserAnalyticsResponse(result), "User analytics fetched"));
	}

	@GetMapping
	@Operation(summary = "List users", description = "Get paginated users for admin management with optional status, role and search filters")
	public ResponseEntity<ApiResponse<List<UserSummaryResponse>>> listUsers(
			@RequestParam(required = false) UserStatus status,
			@RequestParam(required = false) UserRole role,
			@RequestParam(required = false) String search,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(AdminValidationConstants.ADMIN_PAGE_MAX_SIZE) int size) {
		OffsetPagination safe = OffsetPagination.of(page, size);
		var result = listUsersQueryPort.execute(
				adminUserDtoMapper.toListUsersQuery(status, role, search, safe.page(), safe.size()));
		List<UserSummaryResponse> users = adminUserDtoMapper.toUserSummaryResponses(result);
		PageMetadata paging = adminUserDtoMapper.toUserListPaging(result);
		return ResponseEntity.ok(ApiResponse.successWithPaging(users, paging, "Users fetched"));
	}

	@GetMapping("/{userId}")
	@Operation(summary = "Get user detail", description = "Get full user profile details by user ID for admin management")
	public ResponseEntity<ApiResponse<UserDetailResponse>> getUserById(@PathVariable String userId) {
		var result = getUserByIdQueryPort.execute(adminUserDtoMapper.toGetUserQuery(userId));
		return ResponseEntity.ok(ApiResponse.success(adminUserDtoMapper.toUserDetailResponse(result), "User fetched"));
	}

	@PutMapping("/{userId}/roles")
	@PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
	@Operation(summary = "Update user roles", description = "Replace user roles with the provided role set")
	public ResponseEntity<ApiResponse<UserRolesResponse>> updateRoles(
			@PathVariable String userId,
			@Valid @RequestBody UpdateRolesRequest request) {
		var result = updateUserRolesInputPort.execute(adminUserDtoMapper.toUpdateRolesCommand(userId, request));
		return ResponseEntity.ok(ApiResponse.success(adminUserDtoMapper.toRolesResponse(result), "Roles updated"));
	}

	@DeleteMapping("/{userId}/roles")
	@PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
	@Operation(summary = "Remove user roles", description = "Remove specific roles from a user account")
	public ResponseEntity<ApiResponse<Void>> removeRoles(
			@PathVariable String userId,
			@Valid @RequestBody UpdateRolesRequest request) {
		removeUserRolesInputPort.execute(adminUserDtoMapper.toRemoveRolesCommand(userId, request));
		return ResponseEntity.ok(ApiResponse.success("Roles removed"));
	}

	@PatchMapping("/{userId}/status")
	@Operation(summary = "Update user status", description = "Change account status for a user")
	public ResponseEntity<ApiResponse<UserStatusResponse>> updateStatus(
			Authentication authentication,
			@PathVariable String userId,
			@Valid @RequestBody UpdateUserStatusRequest request) {
		var result = updateUserStatusInputPort.execute(adminUserDtoMapper.toUpdateStatusCommand(
				authentication.getName(), userId, request));
		return ResponseEntity.ok(ApiResponse.success(adminUserDtoMapper.toStatusResponse(result), "Status updated"));
	}

	@PostMapping("/unlock")
	@Operation(summary = "Unlock account", description = "Unlock a locked user account by admin")
	public ResponseEntity<ApiResponse<Void>> unlockAccount(
			Authentication authentication,
			@Valid @RequestBody UnlockAccountRequest request) {
		unlockAccountInputPort.execute(securityDtoMapper.toUnlockAccountCommand(
				authentication.getName(), request.userId()));
		return ResponseEntity.ok(ApiResponse.success("Account unlocked"));
	}
}
