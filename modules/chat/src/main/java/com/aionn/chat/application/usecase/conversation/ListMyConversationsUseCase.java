package com.aionn.chat.application.usecase.conversation;

import com.aionn.chat.application.dto.conversation.result.ConversationResult;
import com.aionn.chat.application.policy.ChatConversationPolicy;
import com.aionn.chat.application.port.in.conversation.ListMyConversationsQueryPort;
import com.aionn.chat.application.service.ConversationService;
import com.aionn.chat.domain.valueobject.ConversationScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListMyConversationsUseCase implements ListMyConversationsQueryPort {

    private final ConversationService conversationService;
    private final ChatConversationPolicy conversationPolicy;

    @Override
    public List<ConversationResult> execute(String userId, boolean includeArchived, String search, int limit,
            ConversationScope scope) {
        int safeLimit = Math.clamp(limit, 1, conversationPolicy.listMaxLimit());
        return conversationService.listForUser(userId, includeArchived, search, safeLimit, scope);
    }
}
