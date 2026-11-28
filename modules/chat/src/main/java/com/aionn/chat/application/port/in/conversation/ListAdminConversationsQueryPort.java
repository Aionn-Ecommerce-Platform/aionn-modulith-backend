package com.aionn.chat.application.port.in.conversation;

import com.aionn.chat.application.dto.common.PageResult;
import com.aionn.chat.application.dto.conversation.result.ConversationResult;

public interface ListAdminConversationsQueryPort {
    PageResult<ConversationResult> execute(String search, int page, int size);
}
