package com.aionn.chat.application.port.in.conversation;

import com.aionn.chat.application.dto.conversation.result.ConversationResult;
import com.aionn.chat.domain.valueobject.ConversationScope;

import java.util.List;

public interface ListMyConversationsQueryPort {
    List<ConversationResult> execute(String userId, boolean includeArchived, String search, int limit,
            ConversationScope scope);
}
