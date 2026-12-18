package com.aionn.contracts.port.identity;






public interface UserRoleCommandPort {

    void ensureRole(String userId, String role);
}
