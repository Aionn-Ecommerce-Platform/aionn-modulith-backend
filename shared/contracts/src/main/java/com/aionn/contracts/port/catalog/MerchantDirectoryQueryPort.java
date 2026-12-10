package com.aionn.contracts.port.catalog;

import java.util.List;

/**
 * Resolves merchants by display name for modules that need name-based search
 * without joining the catalog schema.
 */
public interface MerchantDirectoryQueryPort {

    List<String> findMerchantIdsByName(String query, int limit);
}
