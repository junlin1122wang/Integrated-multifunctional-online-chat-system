package com.chat.im.websocket;

import com.chat.im.common.enums.UserStatus;
import java.time.LocalDateTime;
import java.util.List;

public final class ConversationEventPayloads {

    private ConversationEventPayloads() {
    }

    public record PresenceChangedPayload(
        Long userId,
        String username,
        UserStatus status
    ) {
    }

    public record MessageDeliveryPayload(
        Long messageId,
        Long conversationId,
        MessageEnvelope message,
        LocalDateTime deliveredAt
    ) {
    }

    public record MessageReadPayload(
        Long conversationId,
        Long readerUserId,
        String readerUsername,
        List<Long> messageIds,
        LocalDateTime readAt
    ) {
    }

    public record MessageRecalledPayload(
        Long messageId,
        Long conversationId,
        boolean recalled
    ) {
    }

    public record MessageReplyPayload(
        Long messageId,
        String senderNickname,
        String contentPreview
    ) {
    }

    public record TypingPayload(
        Long conversationId,
        Long userId,
        String username,
        String nickname,
        boolean typing
    ) {
    }

    public record CallInvitePayload(
        String sessionId,
        Long conversationId,
        Long fromUserId,
        String fromUsername,
        String fromNickname,
        String callType
    ) {
    }

    public record CallResponsePayload(
        String sessionId,
        Long conversationId,
        Long fromUserId,
        String fromUsername,
        String fromNickname,
        boolean accepted,
        String reason
    ) {
    }

    public record CallSignalPayload(
        String sessionId,
        Long conversationId,
        Long fromUserId,
        String fromUsername,
        String fromNickname,
        String signalType,
        String sdp,
        String candidate,
        String sdpMid,
        Integer sdpMLineIndex
    ) {
    }

    public record CallEndedPayload(
        String sessionId,
        Long conversationId,
        Long fromUserId,
        String fromUsername,
        String fromNickname,
        String reason
    ) {
    }

    public record MessageSystemMeta(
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
        public MessageSystemMeta(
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

    public record MessageEssenceMeta(
        Long setByUserId,
        String setByNickname,
        LocalDateTime setAt
    ) {
    }

    public record MessageEnvelope(
        Long id,
        Long conversationId,
        String contentType,
        String content,
        boolean recalled,
        MessageSender sender,
        LocalDateTime sendTime,
        List<Long> atUserIds,
        MessageReplyPayload replyTo,
        MessageSystemMeta systemMeta,
        MessageEssenceMeta essenceMeta,
        String deliveryStatus,
        LocalDateTime deliveredAt,
        LocalDateTime readAt
    ) {
    }

    public record MessageSender(
        Long id,
        String username,
        String nickname,
        String avatarUrl
    ) {
    }
}
