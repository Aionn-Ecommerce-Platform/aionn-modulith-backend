package com.aionn.ordering.application.port.in.order;

import java.util.Map;

public interface GetMerchantOrderStatsQueryPort {

    Map<String, Long> execute(String ownerId);
}
