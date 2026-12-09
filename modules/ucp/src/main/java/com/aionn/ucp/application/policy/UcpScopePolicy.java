package com.aionn.ucp.application.policy;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Maps UCP operations to the scopes an agent must hold. Scope names are deliberately
 * capability shaped, while the legacy identity permissions remain accepted so existing
 * agent identities keep working after UCP is wired to them.
 */
public final class UcpScopePolicy {

    public static final String CART_READ = "ucp.cart.read";
    public static final String CART_WRITE = "ucp.cart.write";
    public static final String CHECKOUT_READ = "ucp.checkout.read";
    public static final String CHECKOUT_WRITE = "ucp.checkout.write";
    public static final String CHECKOUT_COMPLETE = "ucp.checkout.complete";
    public static final String ORDER_READ = "ucp.order.read";
    public static final String IDENTITY_LINK = "ucp.identity.link";
    public static final String FULL_ACCESS = "ucp.full";

    /** Legacy default written by agent creation: read-only baseline, no side effects. */
    public static final String BASIC = "scope:basic";
    public static final String FULL = "scope:full";

    private static final Set<String> BASIC_SCOPES = Set.of(CART_READ, CHECKOUT_READ, ORDER_READ);
    private static final Set<String> CATALOG_SCOPES = Set.of();
    private static final Set<String> UNKNOWN_PROTECTED_SCOPES = Set.of(FULL_ACCESS);

    private UcpScopePolicy() {
    }

    public static Set<String> requiredScopes(String method, String path) {
        if (path == null) {
            return UNKNOWN_PROTECTED_SCOPES;
        }
        String normalized = path.toLowerCase();
        if (normalized.startsWith("/ucp/v1/catalog") || normalized.startsWith("/ucp/catalog")) {
            return CATALOG_SCOPES;
        }
        if (normalized.startsWith("/ucp/v1/carts") || normalized.startsWith("/ucp/carts")) {
            return isWrite(method, normalized) ? Set.of(CART_WRITE, "WRITE_CART")
                    : Set.of(CART_READ, "READ_CART");
        }
        if (normalized.startsWith("/ucp/v1/checkout-sessions")
                || normalized.startsWith("/ucp/checkout-sessions")) {
            if (normalized.endsWith("/complete")) {
                return Set.of(CHECKOUT_COMPLETE, "PLACE_ORDERS");
            }
            return isWrite(method, normalized) ? Set.of(CHECKOUT_WRITE, "WRITE_CART")
                    : Set.of(CHECKOUT_READ, "READ_CART");
        }
        if (normalized.startsWith("/ucp/v1/orders") || normalized.startsWith("/ucp/orders")) {
            return Set.of(ORDER_READ, "READ_ORDERS");
        }
        if (normalized.startsWith("/ucp/v1/identity") || normalized.startsWith("/ucp/identity")) {
            return Set.of(IDENTITY_LINK, "READ_PROFILE");
        }
        return UNKNOWN_PROTECTED_SCOPES;
    }

    public static boolean allows(Set<String> granted, Set<String> required) {
        if (required == null || required.isEmpty()) {
            return true;
        }
        if (granted == null || granted.isEmpty()) {
            return false;
        }
        Set<String> effective = expand(granted);
        if (effective.contains(FULL_ACCESS) || effective.contains("*")) {
            return true;
        }
        return required.stream().anyMatch(effective::contains);
    }

    /**
     * Expands legacy scope markers into the concrete scopes they stand for. {@code scope:basic}
     * is the historical agent-creation default and grants read-only access; it deliberately does
     * not imply writes or order placement.
     */
    private static Set<String> expand(Set<String> granted) {
        if (!granted.contains(BASIC) && !granted.contains(FULL)) {
            return granted;
        }
        Set<String> effective = new LinkedHashSet<>(granted);
        if (granted.contains(BASIC)) {
            effective.addAll(BASIC_SCOPES);
        }
        if (granted.contains(FULL)) {
            effective.add(FULL_ACCESS);
        }
        return effective;
    }

    private static boolean isWrite(String method, String path) {
        return path.endsWith("/cancel")
                || "POST".equalsIgnoreCase(method)
                || "PUT".equalsIgnoreCase(method)
                || "PATCH".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method);
    }
}
