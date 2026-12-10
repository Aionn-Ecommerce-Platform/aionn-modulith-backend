package com.aionn.contracts.port.catalog;

import java.util.List;

/**
 * Resolves products by display name for modules that need name-based search
 * without joining the catalog schema.
 */
public interface ProductDirectoryQueryPort {

    List<String> findProductIdsByName(String query, int limit);
}
