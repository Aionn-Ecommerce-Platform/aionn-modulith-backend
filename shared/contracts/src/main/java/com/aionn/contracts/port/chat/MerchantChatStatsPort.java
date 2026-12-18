package com.aionn.contracts.port.chat;

import java.time.Instant;


public interface MerchantChatStatsPort {

    ResponseStats responseStats(String merchantId, Instant since);

    record ResponseStats(long conversations, long respondedConversations, Long medianFirstResponseSeconds) {
    }
}
