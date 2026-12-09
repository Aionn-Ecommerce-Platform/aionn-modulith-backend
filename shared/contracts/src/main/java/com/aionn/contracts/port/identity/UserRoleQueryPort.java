package com.aionn.contracts.port.identity;

/**
 * Read-only role lookup for modules that must enforce a role the identity
 * module owns (for example buyer-only checkout capabilities).
 */
public interface UserRoleQueryPort {

    boolean hasRole(String userId, String role);
}
