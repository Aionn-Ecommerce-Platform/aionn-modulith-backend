package com.aionn.ucp.adapter.rest.controller;

import com.aionn.ucp.adapter.rest.advice.UcpControllerAdvice;
import com.aionn.ucp.adapter.rest.dto.cart.request.UcpCartRequest;
import com.aionn.ucp.adapter.rest.dto.cart.response.UcpCartResponse;
import com.aionn.ucp.adapter.rest.dto.cart.response.UcpItemResponse;
import com.aionn.ucp.adapter.rest.dto.cart.response.UcpLineItemResponse;
import com.aionn.ucp.adapter.rest.dto.cart.UcpResponseMetadata;
import com.aionn.ucp.adapter.rest.dto.cart.response.UcpTotalResponse;
import com.aionn.ucp.adapter.rest.dto.identity.UcpIdentityModels.UcpIdentityLinkResponse;
import com.aionn.ucp.adapter.rest.support.UcpCallerResolver;
import com.aionn.ucp.application.cart.UcpCartApplicationService;
import com.aionn.ucp.application.port.out.UcpIdentityLinkPort;
import com.aionn.ucp.domain.exception.UcpProtocolException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UcpCartControllerTest {

  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

  @Mock
  private UcpCartApplicationService cartService;

  @Mock
  private UcpIdentityLinkPort identityLinkPort;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders
        .standaloneSetup(new UcpCartController(cartService, new UcpCallerResolver(identityLinkPort, CLOCK)))
        .setControllerAdvice(new UcpControllerAdvice())
        .build();
  }

  private static UcpIdentityLinkResponse activeLink(String customerId) {
    return new UcpIdentityLinkResponse("idlink_1", "plat_a", "subject-1", customerId,
        "ACTIVE", List.of(), Instant.parse("2025-12-01T00:00:00Z"), null, Map.of());
  }

  private UcpCartResponse sampleResponse(String cartId) {
    return new UcpCartResponse(
        UcpResponseMetadata.success("2026-08-25"),
        cartId,
        "USD",
        List.of(new UcpLineItemResponse(
            "li_1",
            new UcpItemResponse("sku-1", "Sample Item", 1500L, null),
            1,
            List.of(UcpTotalResponse.subtotal(1500L), UcpTotalResponse.total(1500L)))),
        List.of(UcpTotalResponse.subtotal(1500L), UcpTotalResponse.total(1500L)),
        "2026-09-25T10:00:00Z",
        null);
  }

  @Test
  void createCartReturns201WithResponse() throws Exception {
    when(cartService.createCart(any(UcpCartRequest.class), any())).thenReturn(sampleResponse("cart_123"));

    String requestBody = """
        {
          "line_items": [
            {
              "item": { "id": "sku-1" },
              "quantity": 1
            }
          ]
        }
        """;

    mockMvc.perform(post("/ucp/v1/carts")
        .contentType(MediaType.APPLICATION_JSON)
        .content(requestBody))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.ucp.version").value("2026-08-25"))
        .andExpect(jsonPath("$.id").value("cart_123"))
        .andExpect(jsonPath("$.currency").value("USD"))
        .andExpect(jsonPath("$.totals[0].amount").value(1500));
  }

  @Test
  void getCartReturns200WithResponse() throws Exception {
    when(cartService.getCart(eq("cart_123"), any())).thenReturn(sampleResponse("cart_123"));

    mockMvc.perform(get("/ucp/v1/carts/cart_123"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("cart_123"))
        .andExpect(jsonPath("$.line_items[0].item.id").value("sku-1"));
  }

  @Test
  void getCartNotFoundReturnsCanonicalUcpError() throws Exception {
    when(cartService.getCart(eq("cart_unknown"), any()))
        .thenThrow(new UcpProtocolException(404, "cart_not_found", "Cart not found: cart_unknown", "error", "$.id"));

    mockMvc.perform(get("/ucp/v1/carts/cart_unknown"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.ucp.status").value("error"))
        .andExpect(jsonPath("$.messages[0].code").value("cart_not_found"))
        .andExpect(jsonPath("$.messages[0].path").value("$.id"));
  }

  @Test
  void updateCartReturns200WithUpdatedResponse() throws Exception {
    when(cartService.updateCart(eq("cart_123"), any(UcpCartRequest.class), any()))
        .thenReturn(sampleResponse("cart_123"));

    String requestBody = """
        {
          "line_items": [
            {
              "item": { "id": "sku-1" },
              "quantity": 2
            }
          ]
        }
        """;

    mockMvc.perform(put("/ucp/v1/carts/cart_123")
        .contentType(MediaType.APPLICATION_JSON)
        .content(requestBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("cart_123"));
  }

  @Test
  void cancelCartReturns200WithResponse() throws Exception {
    when(cartService.cancelCart(eq("cart_123"), any())).thenReturn(sampleResponse("cart_123"));

    mockMvc.perform(post("/ucp/v1/carts/cart_123/cancel"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("cart_123"));
  }

  @Test
  void platformCredentialOwnsGuestCart() throws Exception {
    when(cartService.getCart("cart_123", "ucp:platform:plat_a")).thenReturn(sampleResponse("cart_123"));

    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
        "ucp:platform:plat_a", null, List.of(new SimpleGrantedAuthority("ROLE_UCP_PLATFORM")));

    mockMvc.perform(get("/ucp/v1/carts/cart_123").principal(auth))
        .andExpect(status().isOk());

    verify(cartService).getCart("cart_123", "ucp:platform:plat_a");
  }

  @Test
  void platformCredentialWithLinkedSubjectActsForLinkedCustomer() throws Exception {
    when(identityLinkPort.findByPlatformAndSubject("plat_a", "subject-1"))
        .thenReturn(Optional.of(activeLink("buyer-9")));
    when(cartService.getCart("cart_123", "buyer-9")).thenReturn(sampleResponse("cart_123"));

    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
        "ucp:platform:plat_a", null, List.of(new SimpleGrantedAuthority("ROLE_UCP_PLATFORM")));

    mockMvc.perform(get("/ucp/v1/carts/cart_123")
        .principal(auth)
        .header("X-UCP-Subject", "subject-1"))
        .andExpect(status().isOk());

    verify(cartService).getCart("cart_123", "buyer-9");
  }

  @Test
  void platformCredentialWithUnknownSubjectIsRejected() throws Exception {
    when(identityLinkPort.findByPlatformAndSubject("plat_a", "unknown"))
        .thenReturn(Optional.empty());

    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
        "ucp:platform:plat_a", null, List.of(new SimpleGrantedAuthority("ROLE_UCP_PLATFORM")));

    mockMvc.perform(get("/ucp/v1/carts/cart_123")
        .principal(auth)
        .header("X-UCP-Subject", "unknown"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.messages[0].code").value("identity_link_required"));
  }

  @Test
  void buyerPrincipalIgnoresSubjectHeader() throws Exception {
    when(cartService.getCart("cart_123", "buyer-1")).thenReturn(sampleResponse("cart_123"));

    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
        "buyer-1", null, List.of(new SimpleGrantedAuthority("ROLE_USER")));

    mockMvc.perform(get("/ucp/v1/carts/cart_123")
        .principal(auth)
        .header("X-UCP-Subject", "someone-else"))
        .andExpect(status().isOk());

    verify(cartService).getCart("cart_123", "buyer-1");
  }
}
