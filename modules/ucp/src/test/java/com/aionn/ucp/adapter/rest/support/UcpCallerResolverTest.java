package com.aionn.ucp.adapter.rest.support;

import com.aionn.ucp.adapter.rest.dto.identity.UcpIdentityModels.UcpIdentityLinkResponse;
import com.aionn.ucp.application.port.out.UcpIdentityLinkPort;
import com.aionn.ucp.domain.exception.UcpProtocolException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UcpCallerResolverTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

    @Mock
    private UcpIdentityLinkPort identityLinkPort;

    private UcpCallerResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new UcpCallerResolver(identityLinkPort, CLOCK);
    }

    private static Authentication auth(String name, String role) {
        return new UsernamePasswordAuthenticationToken(
                name, null, List.of(new SimpleGrantedAuthority(role)));
    }

    private static UcpIdentityLinkResponse link(String customerId, String status, Instant expiresAt) {
        return new UcpIdentityLinkResponse("idlink_1", "plat_a", "subject-1", customerId,
                status, List.of(), Instant.parse("2025-12-01T00:00:00Z"), expiresAt, Map.of());
    }

    @Test
    void returnsNullForUnauthenticatedCaller() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(resolver.resolveUserId(null, request)).isNull();
        assertThat(resolver.resolveUserId(auth("anonymousUser", "ROLE_ANONYMOUS"), request)).isNull();
    }

    @Test
    void buyerAndAgentPrincipalsAreAlreadyTheCustomer() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-UCP-Subject", "ignored");

        assertThat(resolver.resolveUserId(auth("buyer-1", "ROLE_USER"), request)).isEqualTo("buyer-1");
        assertThat(resolver.resolveUserId(auth("buyer-1", "ROLE_UCP_AGENT"), request)).isEqualTo("buyer-1");
    }

    @Test
    void platformCredentialWithoutSubjectKeepsIsolatedGuestPrincipal() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(resolver.resolveUserId(auth("ucp:platform:plat_a", "ROLE_UCP_PLATFORM"), request))
                .isEqualTo("ucp:platform:plat_a");
    }

    @Test
    void platformCredentialWithActiveLinkResolvesToCustomer() {
        when(identityLinkPort.findByPlatformAndSubject("plat_a", "subject-1"))
                .thenReturn(Optional.of(link("buyer-9", "ACTIVE", null)));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-UCP-Subject", "subject-1");

        assertThat(resolver.resolveUserId(auth("ucp:platform:plat_a", "ROLE_UCP_PLATFORM"), request))
                .isEqualTo("buyer-9");
    }

    @Test
    void platformSubjectIsScopedToTheAuthenticatedPlatform() {
        when(identityLinkPort.findByPlatformAndSubject("plat_b", "subject-1"))
                .thenReturn(Optional.empty());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-UCP-Subject", "subject-1");

        // The platform id always comes from the credential, so plat_b cannot borrow plat_a's link.
        assertThatThrownBy(() -> resolver.resolveUserId(
                auth("ucp:platform:plat_b", "ROLE_UCP_PLATFORM"), request))
                .isInstanceOf(UcpProtocolException.class)
                .extracting(ex -> ((UcpProtocolException) ex).getStatusCode())
                .isEqualTo(403);
    }

    @Test
    void unknownSubjectFailsClosed() {
        when(identityLinkPort.findByPlatformAndSubject("plat_a", "unknown"))
                .thenReturn(Optional.empty());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-UCP-Subject", "unknown");

        assertThatThrownBy(() -> resolver.resolveUserId(
                auth("ucp:platform:plat_a", "ROLE_UCP_PLATFORM"), request))
                .isInstanceOf(UcpProtocolException.class)
                .satisfies(ex -> {
                    UcpProtocolException ucp = (UcpProtocolException) ex;
                    assertThat(ucp.getStatusCode()).isEqualTo(403);
                    assertThat(ucp.getErrorCode()).isEqualTo("identity_link_required");
                });
    }

    @Test
    void inactiveOrExpiredLinkFailsClosed() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-UCP-Subject", "subject-1");
        Authentication platform = auth("ucp:platform:plat_a", "ROLE_UCP_PLATFORM");

        when(identityLinkPort.findByPlatformAndSubject("plat_a", "subject-1"))
                .thenReturn(Optional.of(link("buyer-9", "REVOKED", null)));
        assertThatThrownBy(() -> resolver.resolveUserId(platform, request))
                .isInstanceOf(UcpProtocolException.class)
                .satisfies(ex -> assertThat(((UcpProtocolException) ex).getErrorCode())
                        .isEqualTo("identity_link_inactive"));

        when(identityLinkPort.findByPlatformAndSubject("plat_a", "subject-1"))
                .thenReturn(Optional.of(link("buyer-9", "ACTIVE",
                        Instant.parse("2025-12-31T23:59:59Z"))));
        assertThatThrownBy(() -> resolver.resolveUserId(platform, request))
                .isInstanceOf(UcpProtocolException.class)
                .satisfies(ex -> assertThat(((UcpProtocolException) ex).getErrorCode())
                        .isEqualTo("identity_link_inactive"));
    }
}
