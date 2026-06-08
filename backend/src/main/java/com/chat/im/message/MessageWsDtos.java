package com.chat.im.message;

import jakarta.validation.constraints.NotNull;

public final class MessageWsDtos {

    private MessageWsDtos() {
    }

    public record MarkReadRequest(
        @NotNull(message = "Conversation is required")
        Long conversationId,
        Long lastReadMessageId
    ) {
    }

    public record RecallMessageRequest(
        @NotNull(message = "Message is required")
        Long messageId
    ) {
    }

    public record TypingRequest(
        @NotNull(message = "Conversation is required")
        Long conversationId,
        @NotNull(message = "Typing flag is required")
        Boolean typing
    ) {
    }
}
