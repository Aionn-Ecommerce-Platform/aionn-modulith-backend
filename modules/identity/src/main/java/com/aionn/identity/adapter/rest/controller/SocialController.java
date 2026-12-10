package com.aionn.identity.adapter.rest.controller;

import com.aionn.identity.adapter.rest.dto.auth.request.LinkSocialRequest;
import com.aionn.identity.adapter.rest.dto.auth.response.SocialLinkResponse;
import com.aionn.identity.adapter.rest.mapper.auth.AuthDtoMapper;
import com.aionn.identity.application.port.in.auth.GetSocialLinksQueryPort;
import com.aionn.identity.application.port.in.auth.LinkSocialInputPort;
import com.aionn.identity.application.port.in.auth.UnlinkSocialInputPort;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.support.idempotency.IdempotentRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth/social-links")
@RequiredArgsConstructor
@Tag(name = "Identity - Social Auth", description = "Identity module: social account linking endpoints")
public class SocialController {

	private final LinkSocialInputPort linkSocialInputPort;
	private final UnlinkSocialInputPort unlinkSocialInputPort;
	private final GetSocialLinksQueryPort getSocialLinksQueryPort;
	private final AuthDtoMapper authDtoMapper;

	@GetMapping
	@PreAuthorize("isAuthenticated()")
	@Operation(summary = "List linked social accounts", description = "List social provider accounts linked to the authenticated user")
	public ResponseEntity<ApiResponse<List<SocialLinkResponse>>> listSocialLinks(Authentication authentication) {
		var result = getSocialLinksQueryPort.execute(authentication.getName());
		return ResponseEntity.ok(ApiResponse.success(
				authDtoMapper.toSocialLinkResponses(result), "Social accounts"));
	}

	@PostMapping
	@PreAuthorize("isAuthenticated()")
	@IdempotentRequest(ttlSeconds = 300)
	@Operation(summary = "Link social account", description = "Link a social provider account to the authenticated user")
	public ResponseEntity<ApiResponse<SocialLinkResponse>> linkSocial(
			Authentication authentication,
			@Valid @RequestBody LinkSocialRequest request) {
		String userId = authentication.getName();
		var result = linkSocialInputPort.execute(authDtoMapper.toLinkSocialCommand(userId, request));
		SocialLinkResponse response = authDtoMapper.toSocialLinkResponse(result);
		return ApiResponse.createdResponse("Social account linked successfully!", response);
	}

	@DeleteMapping("/{provider}")
	@PreAuthorize("isAuthenticated()")
	@Operation(summary = "Unlink social account", description = "Unlink one social provider account from the authenticated user")
	public ResponseEntity<ApiResponse<Void>> unlinkSocial(
			Authentication authentication,
			@PathVariable String provider) {
		String userId = authentication.getName();
		unlinkSocialInputPort.execute(authDtoMapper.toUnlinkSocialCommand(userId, provider));
		return ResponseEntity.ok(ApiResponse.success("Social account unlinked"));
	}

}
