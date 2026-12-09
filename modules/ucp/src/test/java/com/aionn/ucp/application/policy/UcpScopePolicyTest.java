package com.aionn.ucp.application.policy;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class UcpScopePolicyTest {

    @Test
    void mapsCartOperationsToReadAndWriteScopes() {
        assertThat(UcpScopePolicy.requiredScopes("GET", "/ucp/v1/carts/123"))
                .contains("ucp.cart.read", "READ_CART");
        assertThat(UcpScopePolicy.requiredScopes("POST", "/ucp/v1/carts"))
                .contains("ucp.cart.write", "WRITE_CART");
        assertThat(UcpScopePolicy.requiredScopes("POST", "/ucp/v1/carts/123/cancel"))
                .contains("ucp.cart.write", "WRITE_CART");
    }

    @Test
    void mapsCheckoutCompleteToPlaceOrders() {
        assertThat(UcpScopePolicy.requiredScopes("POST", "/ucp/v1/checkout-sessions/chk_1/complete"))
                .contains("ucp.checkout.complete", "PLACE_ORDERS");
        assertThat(UcpScopePolicy.requiredScopes("GET", "/ucp/v1/checkout-sessions/chk_1"))
                .contains("ucp.checkout.read", "READ_CART");
    }

    @Test
    void mapsOrderAndIdentityScopes() {
        assertThat(UcpScopePolicy.requiredScopes("GET", "/ucp/v1/orders/o-1"))
                .contains("ucp.order.read", "READ_ORDERS");
        assertThat(UcpScopePolicy.requiredScopes("POST", "/ucp/v1/identity/links"))
                .contains("ucp.identity.link", "READ_PROFILE");
    }

    @Test
    void catalogIsPublicAndUnknownProtectedPathsFailClosed() {
        assertThat(UcpScopePolicy.requiredScopes("POST", "/ucp/v1/catalog/search")).isEmpty();
        assertThat(UcpScopePolicy.requiredScopes("GET", "/ucp/v1/unknown")).contains("ucp.full");
    }

    @Test
    void legacyBasicScopeIsReadOnlyAndFullScopeGrantsEverything() {
        Set<String> basic = Set.of(UcpScopePolicy.BASIC);
        assertThat(UcpScopePolicy.allows(basic, Set.of(UcpScopePolicy.CART_READ))).isTrue();
        assertThat(UcpScopePolicy.allows(basic, Set.of(UcpScopePolicy.ORDER_READ))).isTrue();
        assertThat(UcpScopePolicy.allows(basic, Set.of(UcpScopePolicy.CART_WRITE))).isFalse();
        assertThat(UcpScopePolicy.allows(basic, Set.of(UcpScopePolicy.CHECKOUT_COMPLETE))).isFalse();

        assertThat(UcpScopePolicy.allows(Set.of(UcpScopePolicy.FULL),
                Set.of(UcpScopePolicy.CART_WRITE))).isTrue();
    }

    @Test
    void allowsAnyMatchingScopeAndFullAccess() {
        assertThat(UcpScopePolicy.allows(Set.of("READ_CART"),
                Set.of("ucp.cart.read", "READ_CART"))).isTrue();
        assertThat(UcpScopePolicy.allows(Set.of("READ_ORDERS"),
                Set.of("ucp.cart.read", "READ_CART"))).isFalse();
        assertThat(UcpScopePolicy.allows(Set.of("ucp.full"), Set.of("ucp.cart.write"))).isTrue();
        assertThat(UcpScopePolicy.allows(Set.of("scope:unknown"), Set.of("ucp.cart.read"))).isFalse();
        assertThat(UcpScopePolicy.allows(Set.of(), Set.of())).isTrue();
    }
}
