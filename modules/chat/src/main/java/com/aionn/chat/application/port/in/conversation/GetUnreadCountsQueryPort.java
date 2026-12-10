package com.aionn.chat.application.port.in.conversation;

import com.aionn.chat.domain.valueobject.ConversationScope;

import java.util.Map;

public interface GetUnreadCountsQueryPort {
    Map<String, Long> execute(String userId, ConversationScope scope);
}
