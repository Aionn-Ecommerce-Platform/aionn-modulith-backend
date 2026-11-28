package com.aionn.chat.application.port.in.conversation;

import com.aionn.chat.application.dto.conversation.command.ConversationCommands;
import com.aionn.chat.application.dto.conversation.result.ConversationResult;

public interface StartSupportConversationInputPort {
    ConversationResult execute(ConversationCommands.StartSupportConversation command);
}
