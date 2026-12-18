package com.aionn.contracts.port.catalog;

import java.util.List;





public interface MerchantDirectoryQueryPort {

    List<String> findMerchantIdsByName(String query, int limit);
}
