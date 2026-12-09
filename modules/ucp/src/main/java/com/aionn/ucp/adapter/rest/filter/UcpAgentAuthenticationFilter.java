package com.aionn.ucp.adapter.rest.filter;

import com.aionn.contracts.port.identity.AgentCredentialPort;
import com.aionn.contracts.port.identity.UserRoleQueryPort;
import com.aionn.ucp.adapter.rest.dto.response.UcpErrorResponse;
import com.aionn.ucp.adapter.rest.dto.UcpMessage;
import com.aionn.ucp.application.UcpProtocolConstants;
import com.aionn.ucp.application.policy.UcpScopePolicy;
import com.aionn.ucp.infrastructure.config.UcpProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Authenticates the UCP platform/agent on {@code /ucp/**} separately from the buyer JWT.
 * Buyer present: validate/record the platform key, buyer stays principal.
 * Agent key: resolves through {@link AgentCredentialPort} and acts as its owner, with the
 * granted scopes enforced per capability.
 * Platform key: sets {@code ROLE_UCP_PLATFORM} and the platform principal.
 * No buyer + missing/invalid key: 401. Catalog stays public.
 */
@Component
public class UcpAgentAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER_API_KEY = "X-UCP-Api-Key";
    public static final String ATTR_PLATFORM_ID = UcpProtocolConstants.ATTR_PLATFORM_ID;
    public static final String ATTR_AGENT_ID = UcpProtocolConstants.ATTR_AGENT_ID;
    public static final String ATTR_AGENT_OWNER_ID = UcpProtocolConstants.ATTR_AGENT_OWNER_ID;
    public static final String ATTR_AGENT_PERMISSIONS = UcpProtocolConstants.ATTR_AGENT_PERMISSIONS;
    public static final String PLATFORM_PRINCIPAL_PREFIX = UcpProtocolConstants.PLATFORM_PRINCIPAL_PREFIX;

    private static final Logger log = LoggerFactory.getLogger(UcpAgentAuthenticationFilter.class);
    private static final String ROLE_UCP_PLATFORM = "ROLE_UCP_PLATFORM";
    private static final String ROLE_UCP_AGENT = "ROLE_UCP_AGENT";

    private final Map<String, String> platformKeys; // apiKey -> platformId
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final UcpProperties properties;
    private final AgentCredentialPort agentCredentialPort;
    private final UserRoleQueryPort userRoleQueryPort;

    public UcpAgentAuthenticationFilter(UcpProperties properties) {
        this(properties, (AgentCredentialPort) null, (UserRoleQueryPort) null);
    }

    @Autowired
    public UcpAgentAuthenticationFilter(UcpProperties properties,
            ObjectProvider<AgentCredentialPort> agentCredentialPort,
            ObjectProvider<UserRoleQueryPort> userRoleQueryPort) {
        this(properties,
                agentCredentialPort != null ? agentCredentialPort.getIfAvailable() : null,
                userRoleQueryPort != null ? userRoleQueryPort.getIfAvailable() : null);
    }

    public UcpAgentAuthenticationFilter(UcpProperties properties, AgentCredentialPort agentCredentialPort) {
        this(properties, agentCredentialPort, null);
    }

    public UcpAgentAuthenticationFilter(UcpProperties properties, AgentCredentialPort agentCredentialPort,
            UserRoleQueryPort userRoleQueryPort) {
        this.properties = properties;
        this.platformKeys = properties != null ? properties.parsePlatformApiKeys() : Map.of();
        this.agentCredentialPort = agentCredentialPort;
        this.userRoleQueryPort = userRoleQueryPort;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        // Only gate the capability endpoints, not the public discovery document.
        return !path.startsWith("/ucp");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        // Discovery is served outside /ucp. Catalog is public by capability policy.
        if (isPublicCatalog(request)) {
            attachPlatformAttributeIfValid(request);
            filterChain.doFilter(request, response);
            return;
        }

        // Neither credential source is wired (tests/standalone): keep the historical pass-through.
        if (platformKeys.isEmpty() && agentCredentialPort == null) {
            filterChain.doFilter(request, response);
            return;
        }

        // Buyer already authenticated; still record a supplied platform key for observability.
        var existing = SecurityContextHolder.getContext().getAuthentication();
        boolean buyerAuthenticated = existing != null && existing.isAuthenticated()
                && !"anonymousUser".equals(existing.getPrincipal());
        if (buyerAuthenticated) {
            attachPlatformAttributeIfValid(request);
            if (!canCompleteCheckout(existing.getName(), request)) {
                writeRoleError(response);
                return;
            }
            filterChain.doFilter(request, response);
            return;
        }

        String apiKey = request.getHeader(HEADER_API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            writeError(response, HttpStatus.UNAUTHORIZED, "signature_missing",
                    "UCP requests require a platform credential or a buyer session");
            return;
        }

        // Agent identities are the preferred credential source. Platform API keys remain
        // supported for pre-provisioned platform integrations.
        AgentCredentialPort.AgentCredential agent = authenticateAgent(apiKey.trim());
        if (agent != null) {
            Set<String> required = UcpScopePolicy.requiredScopes(
                    request.getMethod(), request.getRequestURI());
            if (!UcpScopePolicy.allows(agent.permissions(), required)) {
                writeScopeError(response, required);
                return;
            }
            // Placing an order is buyer-only, and the agent acts as its owner.
            // Admin/staff accounts must not be able to checkout through UCP.
            if (!canCompleteCheckout(agent.ownerId(), request)) {
                writeRoleError(response);
                return;
            }
            bindAgent(agent, request);
            filterChain.doFilter(request, response);
            return;
        }

        String platformId = lookupPlatform(apiKey.trim());
        if (platformId == null) {
            log.debug("UCP credential rejected for {}", request.getRequestURI());
            writeError(response, HttpStatus.UNAUTHORIZED, "signature_invalid",
                    "Invalid platform credential");
            return;
        }
        bindPlatform(platformId, request);
        filterChain.doFilter(request, response);
    }

    private boolean isPublicCatalog(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null && (path.startsWith("/ucp/v1/catalog") || path.startsWith("/ucp/catalog"));
    }

    private AgentCredentialPort.AgentCredential authenticateAgent(String apiKey) {
        if (agentCredentialPort == null) {
            return null;
        }
        try {
            return agentCredentialPort.authenticate(apiKey).orElse(null);
        } catch (RuntimeException ex) {
            log.warn("Agent credential lookup failed: {}", ex.getMessage());
            return null;
        }
    }

    private void bindAgent(AgentCredentialPort.AgentCredential agent, HttpServletRequest request) {
        var auth = new UsernamePasswordAuthenticationToken(
                agent.ownerId(),
                null,
                List.of(new SimpleGrantedAuthority(ROLE_UCP_AGENT)));
        auth.setDetails(agent.agentId());
        SecurityContextHolder.getContext().setAuthentication(auth);
        request.setAttribute(ATTR_AGENT_ID, agent.agentId());
        request.setAttribute(ATTR_AGENT_OWNER_ID, agent.ownerId());
        request.setAttribute(ATTR_AGENT_PERMISSIONS, agent.permissions());
    }

    private void attachPlatformAttributeIfValid(HttpServletRequest request) {
        String apiKey = request.getHeader(HEADER_API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            return;
        }
        String platformId = lookupPlatform(apiKey.trim());
        if (platformId != null) {
            request.setAttribute(ATTR_PLATFORM_ID, platformId);
        }
    }

    private void bindPlatform(String platformId, HttpServletRequest request) {
        String agent = (String) request.getAttribute(UcpHeaderFilter.ATTR_UCP_AGENT);
        String principal = agent != null && !agent.isBlank() ? agent : platformId;
        var auth = new UsernamePasswordAuthenticationToken(
                PLATFORM_PRINCIPAL_PREFIX + platformId,
                null,
                List.of(new SimpleGrantedAuthority(ROLE_UCP_PLATFORM)));
        auth.setDetails(principal);
        SecurityContextHolder.getContext().setAuthentication(auth);
        request.setAttribute(ATTR_PLATFORM_ID, platformId);
    }

    /** Constant-time lookup so the response doesn't reveal a matching key prefix. */
    private String lookupPlatform(String candidate) {
        String matched = null;
        byte[] cand = candidate.getBytes(StandardCharsets.UTF_8);
        for (Map.Entry<String, String> e : platformKeys.entrySet()) {
            byte[] known = e.getKey().getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(cand, known)) {
                matched = e.getValue();
            }
        }
        return matched;
    }

    private boolean canCompleteCheckout(String userId, HttpServletRequest request) {
        if (!isCheckoutComplete(request)) {
            return true;
        }
        if (userRoleQueryPort == null) {
            return true;
        }
        return userRoleQueryPort.hasRole(userId, "BUYER");
    }

    private boolean isCheckoutComplete(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null
                && "POST".equalsIgnoreCase(request.getMethod())
                && path.startsWith("/ucp/v1/checkout-sessions/")
                && path.endsWith("/complete");
    }

    private void writeRoleError(HttpServletResponse response) throws IOException {
        writeError(response, HttpStatus.FORBIDDEN, "buyer_role_required",
                "Checkout completion requires a buyer account");
    }

    private void writeScopeError(HttpServletResponse response, Set<String> required) throws IOException {
        String version = properties != null ? properties.version() : UcpProtocolConstants.VERSION;
        String scopes = String.join(" ", required);
        UcpErrorResponse error = UcpErrorResponse.of(version, "insufficient_scope",
                "Agent credential is missing a required scope: " + scopes,
                UcpMessage.SEVERITY_UNRECOVERABLE);
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setHeader("WWW-Authenticate", "Bearer error=\"insufficient_scope\"");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(error));
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String code, String message)
            throws IOException {
        String version = properties != null ? properties.version() : UcpProtocolConstants.VERSION;
        UcpErrorResponse error = UcpErrorResponse.of(version, code, message, UcpMessage.SEVERITY_UNRECOVERABLE);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(error));
    }
}
