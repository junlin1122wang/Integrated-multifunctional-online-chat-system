package com.chat.im.conversation;

import com.chat.im.common.enums.ContentType;
import com.chat.im.common.enums.ConversationType;
import com.chat.im.common.enums.GroupStatus;
import java.time.LocalDateTime;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class ConversationDtos {

    private ConversationDtos() {
    }

    public record ConversationResponse(
        Long id,
        ConversationType type,
        String title,
        String avatarUrl,
        String lastMessagePreview,
        ContentType lastMessageType,
        Long unreadCount,
        LocalDateTime lastMessageTime,
        Long groupId,
        String notice,
        GroupStatus groupStatus,
        LocalDateTime groupDisbandedAt,
        boolean pinned,
        Long privatePeerUserId,
        String privatePeerUsername,
        String privatePeerNickname
    ) {
    }

    public record PinConversationRequest(boolean pinned) {
    }

    public record SaveConversationDraftRequest(
        @Size(max = 4000, message = "Draft content cannot exceed 4000 characters")
        String content
    ) {
    }

    public record ConversationDraftResponse(
        Long conversationId,
        String content,
        LocalDateTime updatedAt
    ) {
    }

    public record ConversationDraftSummaryResponse(
        List<ConversationDraftResponse> drafts
    ) {
    }
}
