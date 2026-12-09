package com.aionn.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.when;

import com.aionn.identity.application.port.out.auth.AccessTokenClaims;
import com.aionn.identity.application.port.out.auth.AccessTokenIssuerPort;
import com.aionn.identity.application.port.out.auth.AuthSessionPersistencePort;
import com.aionn.identity.application.port.out.auth.TokenBlacklistPort;
import com.aionn.identity.application.port.out.user.UserPersistencePort;
import com.aionn.identity.domain.model.AuthSession;
import com.aionn.identity.domain.model.IdentityUser;
import com.aionn.identity.domain.valueobject.AuthSessionStatus;
import com.aionn.identity.infrastructure.security.web.BearerAuthenticationFilter;
import com.aionn.platform.infrastructure.outbox.OutboxDeadLetterService;
import com.aionn.ucp.adapter.rest.controller.DiscoveryController;
import com.aionn.ucp.adapter.rest.controller.UcpOrderController;
import com.aionn.ucp.adapter.rest.support.UcpCallerResolver;
import com.aionn.ucp.application.order.UcpOrderApplicationService;
import com.aionn.ucp.infrastructure.schema.PinnedBusinessProfileValidator;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.beans.factory.annotation.Autowired;

@SpringBootTest(classes = ApiSecurityConfigIntegrationTest.TestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = "SECURITY_CORS_ALLOWED_ORIGINS=https://frontend.example")
class ApiSecurityConfigIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private AccessTokenIssuerPort tokenIssuer;

        @MockitoBean
        private TokenBlacklistPort tokenBlacklist;

        @MockitoBean
        private AuthSessionPersistencePort authSessionPersistencePort;

        @MockitoBean
        private UserPersistencePort userPersistencePort;

        @MockitoBean
        private OutboxDeadLetterService outboxDeadLetterService;

        @MockitoBean
        private UcpOrderApplicationService ucpOrderApplicationService;

        @MockitoBean
        private UcpCallerResolver ucpCallerResolver;

        @Test
        void unmatchedRequestRequiresAuthenticationAndReceivesSecurityHeaders() throws Exception {
                mockMvc.perform(get("/test/ping"))
                                .andExpect(status().isForbidden())
                                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                                .andExpect(header().string("X-Frame-Options", "DENY"))
                                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));
        }

        @Test
        void explicitlyPublicRouteDoesNotRequireAuthentication() throws Exception {
                mockMvc.perform(get("/api/v1/catalog/products/example"))
                                .andExpect(status().isNotFound());
        }

        @Test
        void wsChatRouteIsPermittedWithoutAuthentication() throws Exception {
                mockMvc.perform(get("/ws/chat/info"))
                                .andExpect(status().isNotFound());
        }

        @Test
        void ucpDiscoveryIsPublicButCommerceRoutesRemainProtected() throws Exception {
                mockMvc.perform(get("/.well-known/ucp"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.ucp.version").value("2026-08-25"))
                                .andExpect(jsonPath("$.ucp.payment_handlers").isMap());
                mockMvc.perform(get("/ucp/v1/carts/cart-1"))
                                .andExpect(status().isForbidden());
                mockMvc.perform(get("/ucp/v1/checkout-sessions/chk-1"))
                                .andExpect(status().isForbidden());
                mockMvc.perform(post("/ucp/v1/checkout-sessions"))
                                .andExpect(status().isForbidden());
                mockMvc.perform(get("/ucp/v1/orders/ord-1"))
                                .andExpect(status().isForbidden());
                mockMvc.perform(post("/.well-known/ucp"))
                                .andExpect(status().isForbidden());
        }

        @Test
        void actuatorEndpointsOutsideAllowListAreDenied() throws Exception {
                mockMvc.perform(get("/actuator/env"))
                                .andExpect(status().isForbidden());
        }

        @Test
        void healthEndpointIsPublic() throws Exception {
                mockMvc.perform(get("/actuator/health"))
                                .andExpect(status().isOk());
        }

        @Test
        void validBearerTokenAuthenticatesProtectedRequest() throws Exception {
                when(tokenIssuer.parseClaims("valid-token"))
                                .thenReturn(Optional.of(
                                                new AccessTokenClaims("user-1", "session-1", null, List.of("USER"))));
                when(authSessionPersistencePort.findById("session-1"))
                                .thenReturn(Optional.of(new AuthSession("session-1", "user-1", "127.0.0.1",
                                                "agent", AuthSessionStatus.ACTIVE, java.time.Instant.now(),
                                                java.time.Instant.now(), java.time.Instant.now().plusSeconds(3600))));
                IdentityUser user = org.mockito.Mockito.mock(IdentityUser.class);
                when(user.isActive()).thenReturn(true);
                when(userPersistencePort.findById("user-1")).thenReturn(Optional.of(user));

                mockMvc.perform(get("/test/ping").header("Authorization", "Bearer valid-token"))
                                .andExpect(status().isNotFound());
        }

        @Test
        void preflightRequestUsesCorsConfiguration() throws Exception {
                mockMvc.perform(options("/test/ping")
                                .header("Origin", "https://frontend.example")
                                .header("Access-Control-Request-Method", "GET")
                                .header("Access-Control-Request-Headers", "Authorization")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Access-Control-Allow-Origin", "https://frontend.example"))
                                .andExpect(header().string("Access-Control-Expose-Headers",
                                                "X-Request-Id, Idempotent-Replay"));
        }

        @Test
        void preflightRequestRejectsUnknownOrigin() throws Exception {
                mockMvc.perform(options("/test/ping")
                                .header("Origin", "https://attacker.example")
                                .header("Access-Control-Request-Method", "GET"))
                                .andExpect(status().isForbidden());
        }

        @SpringBootApplication(exclude = {
                        DataSourceAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class,
                        FlywayAutoConfiguration.class,
                        DataRedisAutoConfiguration.class
        })
        @Import({ ApiSecurityConfig.class,
                        BearerAuthenticationFilter.class,
                        DiscoveryController.class,
                        UcpOrderController.class,
                        PinnedBusinessProfileValidator.class })
        static class TestApplication {
        }
}
