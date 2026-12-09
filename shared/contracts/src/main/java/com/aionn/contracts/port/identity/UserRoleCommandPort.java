package com.aionn.contracts.port.identity;

/**
 * Grants roles owned by the identity module. Used when another module creates
 * a capability (for example a merchant storefront) that the user should be able
 * to manage immediately.
 */
public interface UserRoleCommandPort {

    void ensureRole(String userId, String role);
}
