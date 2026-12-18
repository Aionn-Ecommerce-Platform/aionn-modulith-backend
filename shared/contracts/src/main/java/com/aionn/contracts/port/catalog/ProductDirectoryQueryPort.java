package com.aionn.contracts.port.catalog;

import java.util.List;





public interface ProductDirectoryQueryPort {

    List<String> findProductIdsByName(String query, int limit);
}
