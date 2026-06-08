package com.chat.im.message;

import com.chat.im.common.enums.ContentType;
import com.chat.im.common.enums.MessageDeliveryStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.List;

public final class MessageDtos {

    private MessageDtos() {
    }

    public record SendMessageRequest(
        @NotNull(message = "Conversation is required")
        Long conversationId,
        @NotNull(message = "Content type is required")
        ContentType contentType,
        @NotBlank(message = "Content is required")
        String content,
        List<Long> atUserIds,
        Long replyToMessageId
    ) {
    }

    public record ImportMessageItem(
        @NotNull(message = "Content type is required")
        ContentType contentType,
        @NotBlank(message = "Content is required")
        String content,
        String sendTime
    ) {
    }

    public record ImportMessagesRequest(
        @NotNull(message = "Conversation is required")
        Long conversationId,
        @NotNull(message = "Messages are required")
        List<ImportMessageItem> messages
    ) {
    }

    public record SenderView(Long id, String username, String nickname, String avatarUrl) {
    }

    public record ReplyPreview(
        Long messageId,
        String senderNickname,
        String contentPreview
    ) {
    }

    public record SystemMeta(
        String kind,
        String callType,
        String result,
        Long durationSeconds,
        String summaryText,
        Long orderId,
        String orderStatus,
        Long amount,
        Long totalAmount,
        Integer totalCount,
        Integer claimedCount,
        String distributionType,
        LocalDateTime expiresAt,
        String claimHint,
        Long kingUserId,
        String kingNickname
    ) {
        public SystemMeta(
            String kind,
            String callType,
            String result,
            Long durationSeconds,
            String summaryText
        ) {
            this(
                kind,
                callType,
                result,
                durationSeconds,
                summaryText,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
            );
        }
    }

    public record EssenceMeta(
        Long setByUserId,
        String setByNickname,
        LocalDateTime setAt
    ) {
    }

    public record MessageResponse(
        Long id,
        Long conversationId,
        ContentType contentType,
        String content,
        boolean recalled,
        SenderView sender,
        LocalDateTime sendTime,
        List<Long> atUserIds,
        ReplyPreview replyTo,
        SystemMeta systemMeta,
        EssenceMeta essenceMeta,
        MessageDeliveryStatus deliveryStatus,
        LocalDateTime deliveredAt,
        LocalDateTime readAt
    ) {
    }

    public record MessageSearchResult(
        Long messageId,
        Long conversationId,
        String conversationTitle,
        String conversationAvatarUrl,
        ContentType contentType,
        String contentPreview,
        SenderView sender,
        LocalDateTime sendTime
    ) {
    }

    public record DeleteMessageResponse(Long id, boolean deleted) {
    }

    public record ClearConversationResponse(Long conversationId, int deletedCount) {
    }

    public record RecallResponse(Long id, boolean recalled) {
    }

    public record ImportMessagesResponse(Long conversationId, int importedCount) {
    }
}
