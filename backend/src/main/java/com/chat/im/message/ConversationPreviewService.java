package com.chat.im.message;

import com.chat.im.common.enums.ContentType;
import com.chat.im.common.enums.ConversationType;
import com.chat.im.conversation.Conversation;
import com.chat.im.conversation.ConversationMemberRepository;
import com.chat.im.user.User;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ConversationPreviewService {

    private static final String RECALL_TEXT = "This message was recalled.";

    private final PrivateMessageRepository privateMessageRepository;
    private final GroupMessageRepository groupMessageRepository;
    private final ConversationMemberRepository conversationMemberRepository;

    @Transactional(readOnly = true)
    public ConversationSnapshot resolveForUser(Conversation conversation, User currentUser) {
        if (conversation.getType() == ConversationType.PRIVATE) {
            return resolvePrivatePreview(conversation, currentUser);
        }
        return resolveGroupPreview(conversation, currentUser);
    }

    private ConversationSnapshot resolvePrivatePreview(Conversation conversation, User currentUser) {
        List<PrivateMessage> visibleMessages = privateMessageRepository.findByConversationIdOrderBySendTimeAsc(conversation.getId()).stream()
            .filter(message -> !isPrivateDeletedFor(message, currentUser))
            .toList();
        if (visibleMessages.isEmpty()) {
            return new ConversationSnapshot(null, null, null, null);
        }
        PrivateMessage latest = visibleMessages.get(visibleMessages.size() - 1);
        return new ConversationSnapshot(
            latest.getId(),
            latest.isRecallFlag() ? RECALL_TEXT : preview(latest.getContentType(), latest.getContent()),
            latest.isRecallFlag() ? ContentType.RECALL : latest.getContentType(),
            latest.getSendTime());
    }

    private ConversationSnapshot resolveGroupPreview(Conversation conversation, User currentUser) {
        List<GroupMessage> visibleMessages = groupMessageRepository.findByConversationIdOrderBySendTimeAsc(conversation.getId()).stream()
            .filter(message -> !parseDeletedByUsers(message.getDeletedByUserIds()).contains(currentUser.getId()))
            .toList();
        if (visibleMessages.isEmpty()) {
            return new ConversationSnapshot(null, null, null, null);
        }
        GroupMessage latest = visibleMessages.get(visibleMessages.size() - 1);
        return new ConversationSnapshot(
            latest.getId(),
            latest.isRecallFlag() ? RECALL_TEXT : preview(latest.getContentType(), latest.getContent()),
            latest.isRecallFlag() ? ContentType.RECALL : latest.getContentType(),
            latest.getSendTime());
    }

    @Transactional(readOnly = true)
    public ConversationSnapshot resolveSharedSnapshot(Conversation conversation) {
        if (conversation.getType() == ConversationType.PRIVATE) {
            List<PrivateMessage> remaining = privateMessageRepository.findByConversationIdOrderBySendTimeAsc(conversation.getId()).stream()
                .filter(message -> !message.isDeletedBySender() || !message.isDeletedByRecipient())
                .toList();
            if (remaining.isEmpty()) {
                return new ConversationSnapshot(null, null, null, null);
            }
            PrivateMessage latest = remaining.get(remaining.size() - 1);
            return new ConversationSnapshot(
                latest.getId(),
                latest.isRecallFlag() ? RECALL_TEXT : preview(latest.getContentType(), latest.getContent()),
                latest.isRecallFlag() ? ContentType.RECALL : latest.getContentType(),
                latest.getSendTime());
        }

        int memberCount = conversationMemberRepository.findByConversationId(conversation.getId()).size();
        List<GroupMessage> remaining = groupMessageRepository.findByConversationIdOrderBySendTimeAsc(conversation.getId()).stream()
            .filter(message -> parseDeletedByUsers(message.getDeletedByUserIds()).size() < memberCount)
            .toList();
        if (remaining.isEmpty()) {
            return new ConversationSnapshot(null, null, null, null);
        }
        GroupMessage latest = remaining.get(remaining.size() - 1);
        return new ConversationSnapshot(
            latest.getId(),
            latest.isRecallFlag() ? RECALL_TEXT : preview(latest.getContentType(), latest.getContent()),
            latest.isRecallFlag() ? ContentType.RECALL : latest.getContentType(),
            latest.getSendTime());
    }

    private boolean isPrivateDeletedFor(PrivateMessage message, User currentUser) {
        if (Objects.equals(message.getFromUser().getId(), currentUser.getId())) {
            return message.isDeletedBySender();
        }
        if (Objects.equals(message.getToUser().getId(), currentUser.getId())) {
            return message.isDeletedByRecipient();
        }
        return false;
    }

    private Set<Long> parseDeletedByUsers(String raw) {
        if (raw == null || raw.isBlank()) {
            return new LinkedHashSet<>();
        }
        Set<Long> deletedBy = new LinkedHashSet<>();
        Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .map(Long::valueOf)
            .forEach(deletedBy::add);
        return deletedBy;
    }

    private String preview(ContentType contentType, String content) {
        return switch (contentType) {
            case IMAGE -> "[Image]";
            case AUDIO -> "[Voice]";
            case FILE -> "[File]";
            case EMOJI -> "[Emoji]";
            default -> content.length() > 80 ? content.substring(0, 80) : content;
        };
    }

    public record ConversationSnapshot(
        Long messageId,
        String preview,
        ContentType contentType,
        LocalDateTime sendTime
    ) {
    }
}
