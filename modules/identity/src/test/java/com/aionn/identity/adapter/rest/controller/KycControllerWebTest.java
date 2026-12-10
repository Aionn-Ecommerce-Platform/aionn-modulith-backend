package com.aionn.identity.adapter.rest.controller;

import com.aionn.identity.adapter.rest.dto.kyc.request.CreateKycRequest;
import com.aionn.identity.adapter.rest.dto.kyc.response.KycResponse;
import com.aionn.identity.adapter.rest.dto.kyc.response.KycVerificationSessionResponse;
import com.aionn.identity.adapter.rest.exception.IdentityExceptionHandler;
import com.aionn.identity.adapter.rest.mapper.kyc.KycDtoMapper;
import com.aionn.identity.adapter.rest.support.MockAuthenticationArgumentResolver;
import com.aionn.identity.adapter.rest.support.MockSecurityInterceptor;
import com.aionn.identity.application.dto.kyc.command.CreateKycCommand;
import com.aionn.identity.application.dto.kyc.query.GetKycQuery;
import com.aionn.identity.application.dto.kyc.result.KycResult;
import com.aionn.identity.application.dto.kyc.result.KycVerificationSessionResult;
import com.aionn.identity.application.port.in.kyc.CreateKycInputPort;
import com.aionn.identity.application.port.in.kyc.GenerateKycVerificationSessionInputPort;
import com.aionn.identity.application.port.in.kyc.GetKycQueryPort;
import com.aionn.identity.application.port.in.kyc.ListMyKycQueryPort;
import com.aionn.identity.application.port.in.kyc.RefreshKycStatusInputPort;
import com.aionn.platform.web.support.clientip.ClientIpArgumentResolver;
import com.aionn.platform.infrastructure.web.ClientIpResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.aionn.platform.infrastructure.config.JacksonMapperFactory;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.Duration;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class KycControllerWebTest {

        @Mock
        private ListMyKycQueryPort listMyKycQueryPort;
        @Mock
        private GetKycQueryPort getKycQueryPort;
        @Mock
        private CreateKycInputPort createKycInputPort;
        @Mock
        private GenerateKycVerificationSessionInputPort generateKycVerificationSessionInputPort;
        @Mock
        private RefreshKycStatusInputPort refreshKycStatusInputPort;
        @Mock
        private KycDtoMapper kycDtoMapper;

        private MockMvc mockMvc;

        @BeforeEach
        void setUp() {
                KycController controller = new KycController(listMyKycQueryPort, getKycQueryPort, createKycInputPort,
                                generateKycVerificationSessionInputPort, refreshKycStatusInputPort,
                                kycDtoMapper);

                mockMvc = MockMvcBuilders.standaloneSetup(controller)
                                .setControllerAdvice(new IdentityExceptionHandler())
                                .addInterceptors(new MockSecurityInterceptor())
                                .setMessageConverters(new JacksonJsonHttpMessageConverter(
                                                JacksonMapperFactory.create()))
                                .setCustomArgumentResolvers(
                                                new ClientIpArgumentResolver(new ClientIpResolver()),
                                                new MockAuthenticationArgumentResolver())
                                .build();
        }

        @Test
        void listMyKycReturnsAllKycProfilesForUser() throws Exception {
                Instant now = Instant.now();
                KycResult kyc1 = new KycResult("kyc-1", "user-123", "PASSPORT", "https://blob.url/doc1.pdf",
                                "PENDING", "SHUFTI", "applicant-123", "pending",
                                null, null, null, null, now, null, null, null);
                KycResult kyc2 = new KycResult("kyc-2", "user-123", "ID_CARD", "https://blob.url/doc2.pdf",
                                "APPROVED", "SHUFTI", "applicant-456", "completed",
                                "reviewer-789", "Approved", "admin-001", null, now.minus(Duration.ofDays(5)), now.minus(Duration.ofDays(3)), null, null);
                List<KycResult> results = List.of(kyc1, kyc2);

                KycResponse resp1 = new KycResponse("kyc-1", "user-123", "PASSPORT", "https://blob.url/doc1.pdf",
                                "PENDING", "SHUFTI", "applicant-123", "pending",
                                null, null, null, null, now, null, null, null);
                KycResponse resp2 = new KycResponse("kyc-2", "user-123", "ID_CARD", "https://blob.url/doc2.pdf",
                                "APPROVED", "SHUFTI", "applicant-456", "completed",
                                "reviewer-789", "Approved", "admin-001", null, now.minus(Duration.ofDays(5)), now.minus(Duration.ofDays(3)), null, null);

                when(listMyKycQueryPort.execute("alice@example.com")).thenReturn(results);
                when(kycDtoMapper.toResponses(results)).thenReturn(List.of(resp1, resp2));

                mockMvc.perform(get("/api/v1/kyc")
                                .with(user("alice@example.com").roles("USER")))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data").isArray())
                                .andExpect(jsonPath("$.data[0].kycId").value("kyc-1"))
                                .andExpect(jsonPath("$.data[1].status").value("APPROVED"));

                verify(listMyKycQueryPort).execute("alice@example.com");
        }

        @Test
        void getKycReturnsSpecificKycProfile() throws Exception {
                Instant now = Instant.now();
                KycResult result = new KycResult("kyc-123", "user-456", "PASSPORT", "https://blob.url/doc.pdf",
                                "PENDING", "SHUFTI", "applicant-789", "pending",
                                null, null, null, null, now, null, null, null);
                KycResponse response = new KycResponse("kyc-123", "user-456", "PASSPORT", "https://blob.url/doc.pdf",
                                "PENDING", "SHUFTI", "applicant-789", "pending",
                                null, null, null, null, now, null, null, null);

                when(kycDtoMapper.toGetKycQuery("alice@example.com", "kyc-123"))
                                .thenReturn(new GetKycQuery("user-456", "kyc-123"));
                when(getKycQueryPort.execute(any())).thenReturn(result);
                when(kycDtoMapper.toResponse(result)).thenReturn(response);

                mockMvc.perform(get("/api/v1/kyc/kyc-123")
                                .with(user("alice@example.com").roles("USER")))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.kycId").value("kyc-123"))
                                .andExpect(jsonPath("$.data.status").value("PENDING"));

                verify(getKycQueryPort).execute(any());
        }

        @Test
        void createKycCreatesNewKycProfile() throws Exception {
                Instant now = Instant.now();
                KycResult result = new KycResult("kyc-new-789", "user-123", "ID_CARD", null,
                                "PENDING", null, null, null,
                                null, null, null, null, now, null, null, null);
                KycResponse response = new KycResponse("kyc-new-789", "user-123", "ID_CARD", null,
                                "PENDING", null, null, null,
                                null, null, null, null, now, null, null, null);

                when(kycDtoMapper.toCreateKycCommand(eq("alice@example.com"), any(CreateKycRequest.class)))
                                .thenReturn(new CreateKycCommand("user-123", "ID_CARD"));
                when(createKycInputPort.execute(any())).thenReturn(result);
                when(kycDtoMapper.toResponse(result)).thenReturn(response);

                mockMvc.perform(post("/api/v1/kyc")
                                .with(user("alice@example.com").roles("USER"))
                                .contentType(APPLICATION_JSON)
                                .content("""
                                                {
                                                  "docType": "ID_CARD"
                                                }
                                                """))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.kycId").value("kyc-new-789"))
                                .andExpect(jsonPath("$.data.status").value("PENDING"));

                verify(createKycInputPort).execute(any());
        }

        @Test
        void generateVerificationSessionReturnsHostedUrl() throws Exception {
                KycVerificationSessionResult result = new KycVerificationSessionResult(
                                "kyc-123", "shufti", "kyc-123",
                                "https://app.shuftipro.com/process/verification/token", 3600, true);
                KycVerificationSessionResponse response = new KycVerificationSessionResponse(
                                "kyc-123", "shufti", "kyc-123",
                                "https://app.shuftipro.com/process/verification/token", 3600, true);

                when(generateKycVerificationSessionInputPort.execute(any()))
                                .thenReturn(result);
                when(kycDtoMapper.toVerificationSessionResponse(result)).thenReturn(response);

                mockMvc.perform(post("/api/v1/kyc/kyc-123/verification-session")
                                .with(user("alice@example.com").roles("USER")))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.verificationUrl")
                                                .value("https://app.shuftipro.com/process/verification/token"))
                                .andExpect(jsonPath("$.data.provider").value("shufti"));

                verify(generateKycVerificationSessionInputPort).execute(any());
        }

        @Test
        void unauthorizedRequestReturns401() throws Exception {
                mockMvc.perform(get("/api/v1/kyc"))
                                .andExpect(status().isUnauthorized());

                verifyNoInteractions(listMyKycQueryPort);
        }
}
