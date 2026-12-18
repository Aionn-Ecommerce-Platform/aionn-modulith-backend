package com.aionn.contracts.port.inventory;

import java.util.Collection;
import java.util.Set;





public interface StockAvailabilityQueryPort {


    Set<String> filterAvailable(Collection<String> skuIds);
}
