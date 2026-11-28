package com.aionn.chat.application.usecase.conversation;

import com.aionn.chat.application.dto.common.PageResult;
import com.aionn.chat.application.dto.conversation.result.ConversationResult;
import com.aionn.chat.application.port.in.conversation.ListAdminConversationsQueryPort;
import com.aionn.chat.application.service.ConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ListAdminConversationsUseCase implements ListAdminConversationsQueryPort {

    private final ConversationService conversationService;

    @Override
    public PageResult<ConversationResult> execute(String search, int page, int size) {
        return conversationService.listForAdmin(search, page, size);
    }
}
