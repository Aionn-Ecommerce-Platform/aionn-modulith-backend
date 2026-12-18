package com.aionn.contracts.port.identity;





public interface UserRoleQueryPort {

    boolean hasRole(String userId, String role);
}
