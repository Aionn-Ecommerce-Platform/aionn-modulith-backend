package com.aionn.ucp.adapter.rest.controller;

import com.aionn.platform.web.support.idempotency.IdempotentRequest;
import com.aionn.ucp.application.UcpProtocolConstants;
import com.aionn.ucp.adapter.rest.dto.cart.request.UcpCartRequest;
import com.aionn.ucp.adapter.rest.dto.cart.response.UcpCartResponse;
import com.aionn.ucp.adapter.rest.support.UcpCallerResolver;
import com.aionn.ucp.application.cart.UcpCartApplicationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/ucp/v1/carts", produces = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class UcpCartController {

    private final UcpCartApplicationService cartService;
    private final UcpCallerResolver callerResolver;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @IdempotentRequest(ttlSeconds = UcpProtocolConstants.IDEMPOTENCY_TTL_SECONDS, required = true)
    public UcpCartResponse createCart(
            @Valid @RequestBody UcpCartRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        String userId = callerResolver.resolveUserId(authentication, servletRequest);
        return cartService.createCart(request, userId);
    }

    @GetMapping("/{id}")
    public UcpCartResponse getCart(
            @PathVariable("id") String id,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        String userId = callerResolver.resolveUserId(authentication, servletRequest);
        return cartService.getCart(id, userId);
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @IdempotentRequest(ttlSeconds = UcpProtocolConstants.IDEMPOTENCY_TTL_SECONDS, required = true)
    public UcpCartResponse updateCart(
            @PathVariable("id") String id,
            @Valid @RequestBody UcpCartRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        String userId = callerResolver.resolveUserId(authentication, servletRequest);
        return cartService.updateCart(id, request, userId);
    }

    @PostMapping("/{id}/cancel")
    @IdempotentRequest(ttlSeconds = UcpProtocolConstants.IDEMPOTENCY_TTL_SECONDS, required = true)
    public UcpCartResponse cancelCart(
            @PathVariable("id") String id,
            Authentication authentication,
            HttpServletRequest servletRequest) {
        String userId = callerResolver.resolveUserId(authentication, servletRequest);
        return cartService.cancelCart(id, userId);
    }
}
