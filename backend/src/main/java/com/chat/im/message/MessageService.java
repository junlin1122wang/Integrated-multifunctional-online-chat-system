package com.chat.im.message;

import com.chat.im.chatgroup.ChatGroup;
import com.chat.im.chatgroup.GroupMember;
import com.chat.im.chatgroup.GroupService;
import com.chat.im.common.enums.ContentType;
import com.chat.im.common.enums.ConversationType;
import com.chat.im.common.enums.MessageDeliveryStatus;
import com.chat.im.common.enums.WsEventType;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.conversation.ConversationDraftService;
import com.chat.im.conversation.Conversation;
import com.chat.im.conversation.ConversationMember;
import com.chat.im.conversation.ConversationMemberRepository;
import com.chat.im.conversation.ConversationService;
import com.chat.im.friend.Friendship;
import com.chat.im.friend.FriendshipRepository;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import com.chat.im.websocket.ConversationEventPayloads;
import com.chat.im.websocket.WsEventPublisher;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MessageService {

    private static final String RECALL_TEXT = "This message was recalled.";
    private static final ZoneId SERVER_ZONE = ZoneId.of("Asia/Shanghai");

    private final PrivateMessageRepository privateMessageRepository;
    private final GroupMessageRepository groupMessageRepository;
    private final MessageReceiptRepository messageReceiptRepository;
    private final ConversationService conversationService;
    private final ConversationMemberRepository conversationMemberRepository;
    private final ConversationDraftService conversationDraftService;
    private final UserService userService;
    private final GroupService groupService;
    private final FriendshipRepository friendshipRepository;
    private final WsEventPublisher wsEventPublisher;
    private final ConversationPreviewService conversationPreviewService;

    @Transactional
    public MessageDtos.MessageResponse send(MessageDtos.SendMessageRequest request) {
        User sender = userService.requireUser(SecurityUtils.currentUser().getId());
        return send(sender, request);
    }

    @Transactional
    public MessageDtos.MessageResponse send(User sender, MessageDtos.SendMessageRequest request) {
        Conversation conversation = conversationService.requireConversation(request.conversationId());
        conversationService.requireMember(conversation.getId(), sender);

        MessageDtos.MessageResponse response;
        if (conversation.getType() == ConversationType.PRIVATE) {
            response = sendPrivate(sender, conversation, request);
        } else {
            response = sendGroup(sender, conversation, request);
        }
        if (request.contentType() == ContentType.TEXT && request.content() != null && !request.content().isBlank()) {
            conversationDraftService.deleteDraftForUserConversation(sender, conversation);
        }
        return response;
    }

    @Transactional
    public MessageDtos.MessageResponse createPrivateSystemMessage(
        Conversation conversation,
        User sender,
        User recipient,
        MessageDtos.SystemMeta systemMeta
    ) {
        PrivateMessage message = new PrivateMessage();
        message.setConversation(conversation);
        message.setFromUser(sender);
        message.setToUser(recipient);
        message.setContentType(ContentType.SYSTEM);
        message.setContent(systemMeta == null || systemMeta.summaryText() == null ? "" : systemMeta.summaryText());
        applySystemMeta(message, systemMeta);
        message.setSendTime(messageNow());
        PrivateMessage saved = privateMessageRepository.save(message);

        MessageReceipt receipt = new MessageReceipt();
        receipt.setMessage(saved);
        receipt.setUser(recipient);
        receipt.setDeliveredAt(LocalDateTime.now());
        messageReceiptRepository.save(receipt);

        conversationService.touchConversation(conversation, saved.getId(), saved.getContentType(), preview(saved.getContentType(), saved.getContent()));
        incrementUnreadCounts(conversation, sender.getId());

        MessageDtos.MessageResponse response = toPrivateResponse(saved, sender);
        ConversationEventPayloads.MessageEnvelope eventMessage = toEventMessage(response);
        wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_CREATED, conversation.getId(), eventMessage);
        wsEventPublisher.publishUserEvent(
            recipient.getUsername(),
            WsEventType.MESSAGE_DELIVERED,
            conversation.getId(),
            new ConversationEventPayloads.MessageDeliveryPayload(saved.getId(), conversation.getId(), eventMessage, receipt.getDeliveredAt()));
        return response;
    }

    @Transactional
    public MessageDtos.MessageResponse createGroupSystemMessage(
        Conversation conversation,
        ChatGroup group,
        User sender,
        MessageDtos.SystemMeta systemMeta
    ) {
        GroupMember senderMember = groupService.requireGroupMember(group.getId(), sender.getId());
        GroupMessage message = new GroupMessage();
        message.setConversation(conversation);
        message.setGroup(group);
        message.setFromUser(sender);
        message.setContentType(ContentType.SYSTEM);
        message.setContent(systemMeta == null || systemMeta.summaryText() == null ? "" : systemMeta.summaryText());
        message.setAtUserIds(List.of());
        message.setSenderGroupNickname(senderMember.getGroupNickname());
        applySystemMeta(message, systemMeta);
        message.setSendTime(messageNow());
        GroupMessage saved = groupMessageRepository.save(message);
        conversationService.touchConversation(conversation, saved.getId(), saved.getContentType(), preview(saved.getContentType(), saved.getContent()));
        incrementUnreadCounts(conversation, sender.getId());
        MessageDtos.MessageResponse response = toGroupResponse(saved);
        wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_CREATED, conversation.getId(), toEventMessage(response));
        return response;
    }

    @Transactional
    public MessageDtos.MessageResponse updateSystemMessage(
        Long conversationId,
        Long messageId,
        MessageDtos.SystemMeta systemMeta
    ) {
        Conversation conversation = conversationService.requireConversation(conversationId);
        PrivateMessage privateMessage = privateMessageRepository.findByIdAndConversationId(messageId, conversationId).orElse(null);
        if (privateMessage != null) {
            privateMessage.setContent(systemMeta == null || systemMeta.summaryText() == null ? "" : systemMeta.summaryText());
            applySystemMeta(privateMessage, systemMeta);
            refreshConversationSnapshot(conversation);
            MessageDtos.MessageResponse response = toPrivateResponse(privateMessage, privateMessage.getFromUser());
            wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_CREATED, conversationId, toEventMessage(response));
            conversationService.publishConversationUpdated(conversation, null);
            return response;
        }
        GroupMessage groupMessage = groupMessageRepository.findByIdAndConversationId(messageId, conversationId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "System message not found"));
        groupMessage.setContent(systemMeta == null || systemMeta.summaryText() == null ? "" : systemMeta.summaryText());
        applySystemMeta(groupMessage, systemMeta);
        refreshConversationSnapshot(conversation);
        MessageDtos.MessageResponse response = toGroupResponse(groupMessage);
        wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_CREATED, conversationId, toEventMessage(response));
        conversationService.publishConversationUpdated(conversation, null);
        return response;
    }

    @Transactional
    public MessageDtos.ImportMessagesResponse importMessages(MessageDtos.ImportMessagesRequest request) {
        User sender = userService.requireUser(SecurityUtils.currentUser().getId());
        Conversation conversation = conversationService.requireConversation(request.conversationId());
        conversationService.requireMember(conversation.getId(), sender);

        List<MessageDtos.ImportMessageItem> items = request.messages() == null ? List.of() : request.messages().stream()
            .filter(item -> item != null && item.content() != null && !item.content().isBlank())
            .toList();
        if (items.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "No messages to import");
        }

        if (conversation.getType() == ConversationType.PRIVATE) {
            importPrivateMessages(sender, conversation, items);
        } else {
            importGroupMessages(sender, conversation, items);
        }
        refreshConversationSnapshot(conversation);
        conversationService.publishConversationUpdated(conversation, null);
        return new MessageDtos.ImportMessagesResponse(conversation.getId(), items.size());
    }

    @Transactional(readOnly = true)
    public MessageDtos.MessageResponse requireMessageForConversation(Long conversationId, Long messageId, User viewer) {
        Conversation conversation = conversationService.requireConversation(conversationId);
        conversationService.requireMember(conversation.getId(), viewer);
        if (conversation.getType() == ConversationType.PRIVATE) {
            PrivateMessage message = privateMessageRepository.findById(messageId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Message not found"));
            if (!Objects.equals(message.getConversation().getId(), conversationId)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Reply target is not in the current conversation");
            }
            return toPrivateResponse(message, viewer);
        }
        GroupMessage message = groupMessageRepository.findById(messageId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Message not found"));
        if (!Objects.equals(message.getConversation().getId(), conversationId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Reply target is not in the current conversation");
        }
        return toGroupResponse(message);
    }

    @Transactional(readOnly = true)
    public List<MessageDtos.MessageResponse> listConversationMessages(Long conversationId) {
        return listConversationMessages(conversationId, null, null, null, null, null);
    }

    @Transactional(readOnly = true)
    public List<MessageDtos.MessageResponse> listConversationMessages(
        Long conversationId,
        Integer page,
        Integer size,
        String keyword,
        LocalDateTime from,
        LocalDateTime to
    ) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Conversation conversation = conversationService.requireConversation(conversationId);
        conversationService.requireMember(conversationId, currentUser);
        List<MessageDtos.MessageResponse> messages = visibleConversationMessages(conversation, currentUser);

        List<MessageDtos.MessageResponse> filteredMessages = messages.stream()
            .filter(message -> keyword == null || keyword.isBlank()
                || message.content().toLowerCase().contains(keyword.toLowerCase()))
            .filter(message -> from == null || !message.sendTime().isBefore(from))
            .filter(message -> to == null || !message.sendTime().isAfter(to))
            .toList();

        return paginateMessages(filteredMessages, page, size);
    }

    @Transactional(readOnly = true)
    public List<MessageDtos.MessageSearchResult> searchMessages(String keyword, Integer limit) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase();
        if (normalizedKeyword.isEmpty()) {
            return List.of();
        }
        int resolvedLimit = limit == null || limit <= 0 ? 20 : Math.min(limit, 100);
        return conversationMemberRepository.findByUserOrderByConversationLastMessageTimeDesc(currentUser).stream()
            .map(ConversationMember::getConversation)
            .flatMap(conversation -> visibleConversationMessages(conversation, currentUser).stream()
                .filter(message -> message.content().toLowerCase().contains(normalizedKeyword))
                .map(message -> toSearchResult(conversation, currentUser, message)))
            .sorted(Comparator.comparing(MessageDtos.MessageSearchResult::sendTime).reversed())
            .limit(resolvedLimit)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<MessageDtos.MessageResponse> listConversationMessagesAround(
        Long conversationId,
        Long messageId,
        Integer before,
        Integer after
    ) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Conversation conversation = conversationService.requireConversation(conversationId);
        conversationService.requireMember(conversationId, currentUser);
        List<MessageDtos.MessageResponse> visibleMessages = visibleConversationMessages(conversation, currentUser);
        int focusIndex = -1;
        for (int index = 0; index < visibleMessages.size(); index += 1) {
            if (Objects.equals(visibleMessages.get(index).id(), messageId)) {
                focusIndex = index;
                break;
            }
        }
        if (focusIndex < 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Message not found");
        }
        int beforeCount = before == null || before < 0 ? 20 : before;
        int afterCount = after == null || after < 0 ? 20 : after;
        int startInclusive = Math.max(0, focusIndex - beforeCount);
        int endExclusive = Math.min(visibleMessages.size(), focusIndex + afterCount + 1);
        return visibleMessages.subList(startInclusive, endExclusive);
    }

    @Transactional
    public void markConversationRead(Long conversationId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        markConversationRead(currentUser, conversationId, null);
    }

    @Transactional
    public void markConversationRead(User currentUser, Long conversationId, Long lastReadMessageId) {
        Conversation conversation = conversationService.requireConversation(conversationId);
        conversationService.requireMember(conversationId, currentUser);
        List<PrivateMessage> affectedMessages = privateMessageRepository.findTop50ByConversationIdOrderBySendTimeDesc(conversationId).stream()
            .filter(message -> message.getToUser().getId().equals(currentUser.getId()))
            .toList();
        Long resolvedLastReadMessageId = lastReadMessageId != null
            ? lastReadMessageId
            : affectedMessages.stream().map(PrivateMessage::getId).max(Long::compareTo).orElse(null);
        conversationService.markConversationRead(conversationId, currentUser, resolvedLastReadMessageId);
        LocalDateTime readAt = LocalDateTime.now();
        for (PrivateMessage message : affectedMessages) {
            if (message.getToUser().getId().equals(currentUser.getId())) {
                MessageReceipt receipt = messageReceiptRepository.findByMessageIdAndUser(message.getId(), currentUser)
                    .orElseGet(() -> {
                        MessageReceipt created = new MessageReceipt();
                        created.setMessage(message);
                        created.setUser(currentUser);
                        return created;
                    });
                if (receipt.getDeliveredAt() == null) {
                    receipt.setDeliveredAt(readAt);
                }
                receipt.setReadAt(readAt);
                messageReceiptRepository.save(receipt);
            }
        }
        List<Long> messageIds = affectedMessages.stream().map(PrivateMessage::getId).toList();
        ConversationEventPayloads.MessageReadPayload payload = new ConversationEventPayloads.MessageReadPayload(
            conversationId,
            currentUser.getId(),
            currentUser.getUsername(),
            messageIds,
            readAt);
        wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_READ, conversation.getId(), payload);
        for (ConversationMember member : conversationService.members(conversationId)) {
            if (!member.getUser().getId().equals(currentUser.getId())) {
                wsEventPublisher.publishUserEvent(member.getUser().getUsername(), WsEventType.MESSAGE_READ, conversationId, payload);
            }
        }
    }

    @Transactional
    public MessageDtos.RecallResponse recall(Long messageId) {
        return recall(messageId, null);
    }

    @Transactional
    public MessageDtos.RecallResponse recall(Long messageId, Long conversationId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        return recall(currentUser, messageId, conversationId);
    }

    @Transactional
    public MessageDtos.RecallResponse recall(User currentUser, Long messageId) {
        return recall(currentUser, messageId, null);
    }

    @Transactional
    public MessageDtos.RecallResponse recall(User currentUser, Long messageId, Long conversationId) {
        PrivateMessage privateMessage = conversationId == null
            ? privateMessageRepository.findById(messageId).orElse(null)
            : privateMessageRepository.findByIdAndConversationId(messageId, conversationId).orElse(null);
        if (privateMessage != null) {
            ensureRecallAllowed(currentUser.getId(), privateMessage.getFromUser().getId(), privateMessage.getSendTime());
            privateMessage.setRecallFlag(true);
            conversationService.touchConversation(privateMessage.getConversation(), privateMessage.getId(), ContentType.RECALL, RECALL_TEXT);
            conversationService.publishConversationUpdated(privateMessage.getConversation(), null);
            MessageDtos.RecallResponse response = new MessageDtos.RecallResponse(privateMessage.getId(), true);
            ConversationEventPayloads.MessageRecalledPayload payload =
                new ConversationEventPayloads.MessageRecalledPayload(privateMessage.getId(), privateMessage.getConversation().getId(), true);
            wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_RECALLED, privateMessage.getConversation().getId(), payload);
            return response;
        }

        GroupMessage groupMessage = (conversationId == null
            ? groupMessageRepository.findById(messageId)
            : groupMessageRepository.findByIdAndConversationId(messageId, conversationId))
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Message not found"));
        groupService.ensureGroupActive(groupMessage.getGroup());
        ensureRecallAllowed(currentUser.getId(), groupMessage.getFromUser().getId(), groupMessage.getSendTime());
        groupMessage.setRecallFlag(true);
        groupMessage.setEssenceFlag(false);
        groupMessage.setEssenceSetAt(null);
        groupMessage.setEssenceSetByUserId(null);
        conversationService.touchConversation(groupMessage.getConversation(), groupMessage.getId(), ContentType.RECALL, RECALL_TEXT);
        conversationService.publishConversationUpdated(groupMessage.getConversation(), null);
        MessageDtos.RecallResponse response = new MessageDtos.RecallResponse(groupMessage.getId(), true);
        ConversationEventPayloads.MessageRecalledPayload payload =
            new ConversationEventPayloads.MessageRecalledPayload(groupMessage.getId(), groupMessage.getConversation().getId(), true);
        wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_RECALLED, groupMessage.getConversation().getId(), payload);
        return response;
    }

    @Transactional
    public MessageDtos.DeleteMessageResponse deleteMessage(Long messageId) {
        return deleteMessage(messageId, null);
    }

    @Transactional
    public MessageDtos.DeleteMessageResponse deleteMessage(Long messageId, Long conversationId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        PrivateMessage privateMessage = conversationId == null
            ? privateMessageRepository.findById(messageId).orElse(null)
            : privateMessageRepository.findByIdAndConversationId(messageId, conversationId).orElse(null);
        if (privateMessage != null) {
            conversationService.requireMember(privateMessage.getConversation().getId(), currentUser);
            if (Objects.equals(privateMessage.getFromUser().getId(), currentUser.getId())) {
                privateMessage.setDeletedBySender(true);
            } else if (Objects.equals(privateMessage.getToUser().getId(), currentUser.getId())) {
                privateMessage.setDeletedByRecipient(true);
            } else {
                throw new BusinessException(HttpStatus.FORBIDDEN, "Cannot delete this message");
            }
            refreshConversationSnapshot(privateMessage.getConversation());
            conversationService.publishConversationUpdated(privateMessage.getConversation(), null);
            return new MessageDtos.DeleteMessageResponse(messageId, true);
        }

        GroupMessage groupMessage = (conversationId == null
            ? groupMessageRepository.findById(messageId)
            : groupMessageRepository.findByIdAndConversationId(messageId, conversationId))
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Message not found"));
        groupService.ensureGroupActive(groupMessage.getGroup());
        conversationService.requireMember(groupMessage.getConversation().getId(), currentUser);
        Set<Long> deletedBy = parseDeletedByUsers(groupMessage.getDeletedByUserIds());
        deletedBy.add(currentUser.getId());
        groupMessage.setDeletedByUserIds(joinDeletedByUsers(deletedBy));
        refreshConversationSnapshot(groupMessage.getConversation());
        conversationService.publishConversationUpdated(groupMessage.getConversation(), null);
        return new MessageDtos.DeleteMessageResponse(messageId, true);
    }

    @Transactional
    public MessageDtos.ClearConversationResponse clearConversationMessages(Long conversationId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Conversation conversation = conversationService.requireConversation(conversationId);
        conversationService.requireMember(conversationId, currentUser);

        int deletedCount = 0;
        if (conversation.getType() == ConversationType.PRIVATE) {
            List<PrivateMessage> privateMessages = privateMessageRepository.findByConversationIdOrderBySendTimeAsc(conversationId);
            for (PrivateMessage message : privateMessages) {
                if (Objects.equals(message.getFromUser().getId(), currentUser.getId())) {
                    if (!message.isDeletedBySender()) {
                        message.setDeletedBySender(true);
                        deletedCount += 1;
                    }
                } else if (Objects.equals(message.getToUser().getId(), currentUser.getId())) {
                    if (!message.isDeletedByRecipient()) {
                        message.setDeletedByRecipient(true);
                        deletedCount += 1;
                    }
                }
            }
        } else {
            groupService.ensureGroupActive(groupService.requireByConversationId(conversationId));
            List<GroupMessage> groupMessages = groupMessageRepository.findByConversationIdOrderBySendTimeAsc(conversationId);
            for (GroupMessage message : groupMessages) {
                Set<Long> deletedBy = parseDeletedByUsers(message.getDeletedByUserIds());
                if (deletedBy.add(currentUser.getId())) {
                    message.setDeletedByUserIds(joinDeletedByUsers(deletedBy));
                    deletedCount += 1;
                }
            }
        }

        refreshConversationSnapshot(conversation);
        conversationService.publishConversationUpdated(conversation, null);
        return new MessageDtos.ClearConversationResponse(conversationId, deletedCount);
    }

    @Transactional
    public void updateTyping(User currentUser, MessageWsDtos.TypingRequest request) {
        Conversation conversation = conversationService.requireConversation(request.conversationId());
        conversationService.requireMember(conversation.getId(), currentUser);
        ConversationEventPayloads.TypingPayload payload = new ConversationEventPayloads.TypingPayload(
            conversation.getId(),
            currentUser.getId(),
            currentUser.getUsername(),
            currentUser.getNickname(),
            request.typing()
        );
        wsEventPublisher.publishConversationEvent(WsEventType.TYPING, conversation.getId(), payload);
    }

    @Transactional
    MessageDtos.MessageResponse sendPrivate(User sender, Conversation conversation, MessageDtos.SendMessageRequest request) {
        List<ConversationMember> members = conversationService.members(conversation.getId());
        User recipient = members.stream()
            .map(ConversationMember::getUser)
            .filter(candidate -> !candidate.getId().equals(sender.getId()))
            .findFirst()
            .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Recipient not found"));
        ensurePrivateMessagingAllowed(sender, recipient);

        PrivateMessage message = new PrivateMessage();
        message.setConversation(conversation);
        message.setFromUser(sender);
        message.setToUser(recipient);
        message.setContentType(request.contentType());
        message.setContent(request.content());
        applyReplyPreview(conversation, sender, request.replyToMessageId(), message);
        message.setSendTime(messageNow());
        PrivateMessage saved = privateMessageRepository.save(message);

        MessageReceipt receipt = new MessageReceipt();
        receipt.setMessage(saved);
        receipt.setUser(recipient);
        receipt.setDeliveredAt(LocalDateTime.now());
        messageReceiptRepository.save(receipt);

        conversationService.touchConversation(conversation, saved.getId(), saved.getContentType(), preview(saved.getContentType(), saved.getContent()));
        incrementUnreadCounts(members, sender.getId());
        MessageDtos.MessageResponse response = toPrivateResponse(saved, sender);
        ConversationEventPayloads.MessageEnvelope eventMessage = toEventMessage(response);
        wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_CREATED, conversation.getId(), eventMessage);
        wsEventPublisher.publishUserEvent(
            recipient.getUsername(),
            WsEventType.MESSAGE_DELIVERED,
            conversation.getId(),
            new ConversationEventPayloads.MessageDeliveryPayload(saved.getId(), conversation.getId(), eventMessage, receipt.getDeliveredAt()));
        return response;
    }

    @Transactional
    public void deleteMessageByAdmin(Long messageId) {
        PrivateMessage privateMessage = privateMessageRepository.findById(messageId).orElse(null);
        if (privateMessage != null) {
            Conversation conversation = privateMessage.getConversation();
            messageReceiptRepository.deleteByMessageId(messageId);
            privateMessageRepository.delete(privateMessage);
            refreshConversationSnapshot(conversation);
            conversationService.publishConversationUpdated(conversation, null);
            return;
        }

        GroupMessage groupMessage = groupMessageRepository.findById(messageId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Message not found"));
        Conversation conversation = groupMessage.getConversation();
        groupMessageRepository.delete(groupMessage);
        refreshConversationSnapshot(conversation);
        conversationService.publishConversationUpdated(conversation, null);
    }

    private void ensurePrivateMessagingAllowed(User sender, User recipient) {
        if (isBlocked(sender, recipient) || isBlocked(recipient, sender)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Friendship is blocked");
        }
    }

    private boolean isBlocked(User owner, User friend) {
        return friendshipRepository.findByOwnerAndFriend(owner, friend)
            .map(Friendship::isBlocked)
            .orElse(false);
    }

    private void refreshConversationSnapshot(Conversation conversation) {
        ConversationPreviewService.ConversationSnapshot snapshot = conversationPreviewService.resolveSharedSnapshot(conversation);
        if (snapshot.sendTime() == null || snapshot.contentType() == null) {
            clearConversationSnapshot(conversation);
            return;
        }
        applyConversationSnapshot(
            conversation,
            snapshot.messageId(),
            snapshot.contentType(),
            snapshot.preview(),
            snapshot.sendTime());
    }

    private void clearConversationSnapshot(Conversation conversation) {
        conversation.setLastMessageId(null);
        conversation.setLastMessageType(null);
        conversation.setLastMessagePreview(null);
        conversation.setLastMessageTime(null);
    }

    private void applyConversationSnapshot(
        Conversation conversation,
        Long messageId,
        ContentType contentType,
        String preview,
        LocalDateTime sendTime
    ) {
        conversation.setLastMessageId(messageId);
        conversation.setLastMessageType(contentType);
        conversation.setLastMessagePreview(preview);
        conversation.setLastMessageTime(sendTime);
    }

    private <T> List<T> paginateMessages(List<T> messages, Integer page, Integer size) {
        if (page == null || size == null || size <= 0 || page < 0) {
            return messages;
        }
        int total = messages.size();
        int endExclusive = Math.max(0, total - page * size);
        int startInclusive = Math.max(0, endExclusive - size);
        if (startInclusive >= endExclusive) {
            return List.of();
        }
        return messages.subList(startInclusive, endExclusive);
    }

    private List<MessageDtos.MessageResponse> visibleConversationMessages(Conversation conversation, User currentUser) {
        if (conversation.getType() == ConversationType.PRIVATE) {
            return privateMessageRepository.findByConversationIdOrderBySendTimeAsc(conversation.getId()).stream()
                .filter(message -> !isPrivateDeletedFor(message, currentUser))
                .map(message -> toPrivateResponse(message, currentUser))
                .toList();
        }
        return groupMessageRepository.findByConversationIdOrderBySendTimeAsc(conversation.getId()).stream()
            .filter(message -> !isGroupDeletedFor(message, currentUser))
            .map(this::toGroupResponse)
            .toList();
    }

    private MessageDtos.MessageSearchResult toSearchResult(
        Conversation conversation,
        User currentUser,
        MessageDtos.MessageResponse message
    ) {
        return new MessageDtos.MessageSearchResult(
            message.id(),
            conversation.getId(),
            resolveConversationTitle(conversation, currentUser),
            resolveConversationAvatarUrl(conversation, currentUser),
            message.contentType(),
            preview(message.contentType(), message.content()),
            message.sender(),
            message.sendTime());
    }

    private String resolveConversationTitle(Conversation conversation, User currentUser) {
        if (conversation.getType() == ConversationType.GROUP) {
            return conversation.getTitle();
        }
        return conversationService.members(conversation.getId()).stream()
            .map(ConversationMember::getUser)
            .filter(candidate -> !Objects.equals(candidate.getId(), currentUser.getId()))
            .findFirst()
            .map(User::getNickname)
            .orElse(conversation.getTitle());
    }

    private String resolveConversationAvatarUrl(Conversation conversation, User currentUser) {
        if (conversation.getType() == ConversationType.GROUP) {
            return conversation.getAvatarUrl();
        }
        return conversationService.members(conversation.getId()).stream()
            .map(ConversationMember::getUser)
            .filter(candidate -> !Objects.equals(candidate.getId(), currentUser.getId()))
            .findFirst()
            .map(User::getAvatarUrl)
            .orElse(conversation.getAvatarUrl());
    }

    private LocalDateTime messageNow() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private void importPrivateMessages(User sender, Conversation conversation, List<MessageDtos.ImportMessageItem> items) {
        List<ConversationMember> members = conversationService.members(conversation.getId());
        User recipient = members.stream()
            .map(ConversationMember::getUser)
            .filter(candidate -> !candidate.getId().equals(sender.getId()))
            .findFirst()
            .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Recipient not found"));

        LocalDateTime latestSendTime = null;
        Long latestMessageId = null;
        ContentType latestMessageType = null;
        String latestPreview = null;

        for (MessageDtos.ImportMessageItem item : items) {
            PrivateMessage message = new PrivateMessage();
            message.setConversation(conversation);
            message.setFromUser(sender);
            message.setToUser(recipient);
            message.setContentType(item.contentType());
            message.setContent(item.content().trim());
            LocalDateTime sendTime = resolveImportedSendTime(item.sendTime());
            message.setSendTime(sendTime);
            PrivateMessage saved = privateMessageRepository.save(message);
            latestSendTime = sendTime;
            latestMessageId = saved.getId();
            latestMessageType = saved.getContentType();
            latestPreview = preview(saved.getContentType(), saved.getContent());
        }

        if (latestMessageId != null && latestSendTime != null && latestMessageType != null && latestPreview != null) {
            applyConversationSnapshot(conversation, latestMessageId, latestMessageType, latestPreview, latestSendTime);
        }
    }

    private void importGroupMessages(User sender, Conversation conversation, List<MessageDtos.ImportMessageItem> items) {
        ChatGroup group = groupService.requireByConversationId(conversation.getId());
        groupService.requireGroupMember(group.getId(), sender.getId());
        groupService.ensureGroupActive(group);

        LocalDateTime latestSendTime = null;
        Long latestMessageId = null;
        ContentType latestMessageType = null;
        String latestPreview = null;

        for (MessageDtos.ImportMessageItem item : items) {
            GroupMessage message = new GroupMessage();
            message.setConversation(conversation);
            message.setGroup(group);
            message.setFromUser(sender);
            message.setContentType(item.contentType());
            message.setContent(item.content().trim());
            message.setAtUserIds(List.of());
            LocalDateTime sendTime = resolveImportedSendTime(item.sendTime());
            message.setSendTime(sendTime);
            GroupMessage saved = groupMessageRepository.save(message);
            latestSendTime = sendTime;
            latestMessageId = saved.getId();
            latestMessageType = saved.getContentType();
            latestPreview = preview(saved.getContentType(), saved.getContent());
        }

        if (latestMessageId != null && latestSendTime != null && latestMessageType != null && latestPreview != null) {
            applyConversationSnapshot(conversation, latestMessageId, latestMessageType, latestPreview, latestSendTime);
        }
    }

    private LocalDateTime resolveImportedSendTime(String sendTime) {
        if (sendTime == null || sendTime.isBlank()) {
            return messageNow();
        }
        try {
            return OffsetDateTime.parse(sendTime)
                .atZoneSameInstant(SERVER_ZONE)
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException ignored) {
        }
        try {
            return LocalDateTime.parse(sendTime).truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid imported message time");
        }
    }

    @Transactional
    MessageDtos.MessageResponse sendGroup(User sender, Conversation conversation, MessageDtos.SendMessageRequest request) {
        ChatGroup group = groupService.requireByConversationId(conversation.getId());
        GroupMember senderMember = groupService.requireGroupMember(group.getId(), sender.getId());
        groupService.ensureGroupActive(group);
        if (senderMember.getMuteEndTime() != null && senderMember.getMuteEndTime().isAfter(LocalDateTime.now())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "You are muted in this group");
        }

        GroupMessage message = new GroupMessage();
        message.setConversation(conversation);
        message.setGroup(group);
        message.setFromUser(sender);
        message.setContentType(request.contentType());
        message.setContent(request.content());
        message.setAtUserIds(request.atUserIds() == null ? List.of() : request.atUserIds().stream().map(String::valueOf).toList());
        message.setSenderGroupNickname(senderMember.getGroupNickname());
        applyReplyPreview(conversation, sender, request.replyToMessageId(), message);
        message.setSendTime(messageNow());
        GroupMessage saved = groupMessageRepository.save(message);

        conversationService.touchConversation(conversation, saved.getId(), saved.getContentType(), preview(saved.getContentType(), saved.getContent()));
        incrementUnreadCounts(conversation, sender.getId());
        MessageDtos.MessageResponse response = toGroupResponse(saved);
        ConversationEventPayloads.MessageEnvelope eventMessage = toEventMessage(response);
        wsEventPublisher.publishConversationEvent(WsEventType.MESSAGE_CREATED, conversation.getId(), eventMessage);
        if (request.atUserIds() != null) {
            for (Long mentionedUserId : request.atUserIds()) {
                User mentionedUser = userService.requireUser(mentionedUserId);
                wsEventPublisher.publishUserEvent(mentionedUser.getUsername(), WsEventType.MENTIONED, conversation.getId(), eventMessage);
            }
        }
        return response;
    }

    private MessageDtos.MessageResponse toPrivateResponse(PrivateMessage message, User viewer) {
        MessageDeliveryStatus deliveryStatus = null;
        LocalDateTime deliveredAt = null;
        LocalDateTime readAt = null;

        if (viewer.getId().equals(message.getFromUser().getId())) {
            MessageReceipt receipt = messageReceiptRepository.findByMessageIdAndUser(message.getId(), message.getToUser()).orElse(null);
            if (receipt != null) {
                deliveredAt = receipt.getDeliveredAt();
                readAt = receipt.getReadAt();
                if (readAt != null) {
                    deliveryStatus = MessageDeliveryStatus.READ;
                } else if (deliveredAt != null) {
                    deliveryStatus = MessageDeliveryStatus.DELIVERED;
                }
            }
            if (deliveryStatus == null) {
                deliveryStatus = MessageDeliveryStatus.SENT;
            }
        }

        return new MessageDtos.MessageResponse(
            message.getId(),
            message.getConversation().getId(),
            message.isRecallFlag() ? ContentType.RECALL : message.getContentType(),
            message.isRecallFlag() ? RECALL_TEXT : message.getContent(),
            message.isRecallFlag(),
            new MessageDtos.SenderView(
                message.getFromUser().getId(),
                message.getFromUser().getUsername(),
                message.getFromUser().getNickname(),
                message.getFromUser().getAvatarUrl()),
            message.getSendTime(),
            List.of(),
            replyPreview(message.getReplyToMessageId(), message.getReplyToSenderNickname(), message.getReplyToPreview()),
            systemMeta(message),
            null,
            deliveryStatus,
            deliveredAt,
            readAt);
    }

    private MessageDtos.MessageResponse toGroupResponse(GroupMessage message) {
        String senderDisplayName = message.getSenderGroupNickname() == null || message.getSenderGroupNickname().isBlank()
            ? message.getFromUser().getNickname()
            : message.getSenderGroupNickname().trim();
        return new MessageDtos.MessageResponse(
            message.getId(),
            message.getConversation().getId(),
            message.isRecallFlag() ? ContentType.RECALL : message.getContentType(),
            message.isRecallFlag() ? RECALL_TEXT : message.getContent(),
            message.isRecallFlag(),
            new MessageDtos.SenderView(
                message.getFromUser().getId(),
                message.getFromUser().getUsername(),
                senderDisplayName,
                message.getFromUser().getAvatarUrl()),
            message.getSendTime(),
            message.getAtUserIds() == null ? List.of() : message.getAtUserIds().stream().map(Long::valueOf).toList(),
            replyPreview(message.getReplyToMessageId(), message.getReplyToSenderNickname(), message.getReplyToPreview()),
            systemMeta(message),
            essenceMeta(message),
            null,
            null,
            null);
    }

    private void ensureRecallAllowed(Long currentUserId, Long ownerId, LocalDateTime sendTime) {
        if (!ownerId.equals(currentUserId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cannot recall this message");
        }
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

    private ConversationEventPayloads.MessageEnvelope toEventMessage(MessageDtos.MessageResponse response) {
        return new ConversationEventPayloads.MessageEnvelope(
            response.id(),
            response.conversationId(),
            response.contentType().name(),
            response.content(),
            response.recalled(),
            new ConversationEventPayloads.MessageSender(
                response.sender().id(),
                response.sender().username(),
                response.sender().nickname(),
                response.sender().avatarUrl()),
            response.sendTime(),
            response.atUserIds(),
            response.replyTo() == null ? null : new ConversationEventPayloads.MessageReplyPayload(
                response.replyTo().messageId(),
                response.replyTo().senderNickname(),
                response.replyTo().contentPreview()),
            response.systemMeta() == null ? null : new ConversationEventPayloads.MessageSystemMeta(
                response.systemMeta().kind(),
                response.systemMeta().callType(),
                response.systemMeta().result(),
                response.systemMeta().durationSeconds(),
                response.systemMeta().summaryText(),
                response.systemMeta().orderId(),
                response.systemMeta().orderStatus(),
                response.systemMeta().amount(),
                response.systemMeta().totalAmount(),
                response.systemMeta().totalCount(),
                response.systemMeta().claimedCount(),
                response.systemMeta().distributionType(),
                response.systemMeta().expiresAt(),
                response.systemMeta().claimHint(),
                response.systemMeta().kingUserId(),
                response.systemMeta().kingNickname()),
            response.essenceMeta() == null ? null : new ConversationEventPayloads.MessageEssenceMeta(
                response.essenceMeta().setByUserId(),
                response.essenceMeta().setByNickname(),
                response.essenceMeta().setAt()),
            response.deliveryStatus() == null ? null : response.deliveryStatus().name(),
            response.deliveredAt(),
            response.readAt());
    }

    private void applySystemMeta(PrivateMessage message, MessageDtos.SystemMeta systemMeta) {
        if (systemMeta == null) {
            message.setSystemKind(null);
            message.setSystemCallType(null);
            message.setSystemCallResult(null);
            message.setSystemDurationSeconds(null);
            message.setSystemSummaryText(null);
            message.setSystemOrderId(null);
            message.setSystemOrderStatus(null);
            message.setSystemAmount(null);
            message.setSystemTotalAmount(null);
            message.setSystemTotalCount(null);
            message.setSystemClaimedCount(null);
            message.setSystemDistributionType(null);
            message.setSystemExpiresAt(null);
            message.setSystemClaimHint(null);
            message.setSystemKingUserId(null);
            message.setSystemKingNickname(null);
            return;
        }
        message.setSystemKind(systemMeta.kind());
        message.setSystemCallType(systemMeta.callType());
        message.setSystemCallResult(systemMeta.result());
        message.setSystemDurationSeconds(systemMeta.durationSeconds());
        message.setSystemSummaryText(systemMeta.summaryText());
        message.setSystemOrderId(systemMeta.orderId());
        message.setSystemOrderStatus(systemMeta.orderStatus());
        message.setSystemAmount(systemMeta.amount());
        message.setSystemTotalAmount(systemMeta.totalAmount());
        message.setSystemTotalCount(systemMeta.totalCount());
        message.setSystemClaimedCount(systemMeta.claimedCount());
        message.setSystemDistributionType(systemMeta.distributionType());
        message.setSystemExpiresAt(systemMeta.expiresAt());
        message.setSystemClaimHint(systemMeta.claimHint());
        message.setSystemKingUserId(systemMeta.kingUserId());
        message.setSystemKingNickname(systemMeta.kingNickname());
    }

    private MessageDtos.SystemMeta systemMeta(PrivateMessage message) {
        if (message.getSystemKind() == null || message.getSystemKind().isBlank()) {
            return null;
        }
        return new MessageDtos.SystemMeta(
            message.getSystemKind(),
            message.getSystemCallType(),
            message.getSystemCallResult(),
            message.getSystemDurationSeconds(),
            message.getSystemSummaryText(),
            message.getSystemOrderId(),
            message.getSystemOrderStatus(),
            message.getSystemAmount(),
            message.getSystemTotalAmount(),
            message.getSystemTotalCount(),
            message.getSystemClaimedCount(),
            message.getSystemDistributionType(),
            message.getSystemExpiresAt(),
            message.getSystemClaimHint(),
            message.getSystemKingUserId(),
            message.getSystemKingNickname());
    }

    private void applySystemMeta(GroupMessage message, MessageDtos.SystemMeta systemMeta) {
        if (systemMeta == null) {
            message.setSystemKind(null);
            message.setSystemCallType(null);
            message.setSystemCallResult(null);
            message.setSystemDurationSeconds(null);
            message.setSystemSummaryText(null);
            message.setSystemOrderId(null);
            message.setSystemOrderStatus(null);
            message.setSystemAmount(null);
            message.setSystemTotalAmount(null);
            message.setSystemTotalCount(null);
            message.setSystemClaimedCount(null);
            message.setSystemDistributionType(null);
            message.setSystemExpiresAt(null);
            message.setSystemClaimHint(null);
            message.setSystemKingUserId(null);
            message.setSystemKingNickname(null);
            return;
        }
        message.setSystemKind(systemMeta.kind());
        message.setSystemCallType(systemMeta.callType());
        message.setSystemCallResult(systemMeta.result());
        message.setSystemDurationSeconds(systemMeta.durationSeconds());
        message.setSystemSummaryText(systemMeta.summaryText());
        message.setSystemOrderId(systemMeta.orderId());
        message.setSystemOrderStatus(systemMeta.orderStatus());
        message.setSystemAmount(systemMeta.amount());
        message.setSystemTotalAmount(systemMeta.totalAmount());
        message.setSystemTotalCount(systemMeta.totalCount());
        message.setSystemClaimedCount(systemMeta.claimedCount());
        message.setSystemDistributionType(systemMeta.distributionType());
        message.setSystemExpiresAt(systemMeta.expiresAt());
        message.setSystemClaimHint(systemMeta.claimHint());
        message.setSystemKingUserId(systemMeta.kingUserId());
        message.setSystemKingNickname(systemMeta.kingNickname());
    }

    private MessageDtos.SystemMeta systemMeta(GroupMessage message) {
        if (message.getSystemKind() == null || message.getSystemKind().isBlank()) {
            return null;
        }
        return new MessageDtos.SystemMeta(
            message.getSystemKind(),
            message.getSystemCallType(),
            message.getSystemCallResult(),
            message.getSystemDurationSeconds(),
            message.getSystemSummaryText(),
            message.getSystemOrderId(),
            message.getSystemOrderStatus(),
            message.getSystemAmount(),
            message.getSystemTotalAmount(),
            message.getSystemTotalCount(),
            message.getSystemClaimedCount(),
            message.getSystemDistributionType(),
            message.getSystemExpiresAt(),
            message.getSystemClaimHint(),
            message.getSystemKingUserId(),
            message.getSystemKingNickname());
    }

    private MessageDtos.EssenceMeta essenceMeta(GroupMessage message) {
        if (!message.isEssenceFlag() || message.getEssenceSetAt() == null || message.getEssenceSetByUserId() == null) {
            return null;
        }
        User setter = userService.requireUser(message.getEssenceSetByUserId());
        return new MessageDtos.EssenceMeta(
            setter.getId(),
            setter.getNickname(),
            message.getEssenceSetAt());
    }

    private void incrementUnreadCounts(Conversation conversation, Long senderUserId) {
        incrementUnreadCounts(conversationService.members(conversation.getId()), senderUserId);
    }

    private void incrementUnreadCounts(List<ConversationMember> members, Long senderUserId) {
        for (ConversationMember member : members) {
            if (!member.getUser().getId().equals(senderUserId)) {
                member.setUnreadCount(member.getUnreadCount() + 1);
            }
        }
    }

    private void applyReplyPreview(
        Conversation conversation,
        User sender,
        Long replyToMessageId,
        PrivateMessage message
    ) {
        MessageDtos.ReplyPreview preview = resolveReplyPreview(conversation.getId(), sender, replyToMessageId);
        if (preview == null) {
            return;
        }
        message.setReplyToMessageId(preview.messageId());
        message.setReplyToSenderNickname(preview.senderNickname());
        message.setReplyToPreview(preview.contentPreview());
    }

    private void applyReplyPreview(
        Conversation conversation,
        User sender,
        Long replyToMessageId,
        GroupMessage message
    ) {
        MessageDtos.ReplyPreview preview = resolveReplyPreview(conversation.getId(), sender, replyToMessageId);
        if (preview == null) {
            return;
        }
        message.setReplyToMessageId(preview.messageId());
        message.setReplyToSenderNickname(preview.senderNickname());
        message.setReplyToPreview(preview.contentPreview());
    }

    private MessageDtos.ReplyPreview resolveReplyPreview(Long conversationId, User sender, Long replyToMessageId) {
        if (replyToMessageId == null) {
            return null;
        }
        MessageDtos.MessageResponse replyTarget = requireMessageForConversation(conversationId, replyToMessageId, sender);
        return new MessageDtos.ReplyPreview(
            replyTarget.id(),
            replyTarget.sender().nickname(),
            preview(replyTarget.contentType(), replyTarget.content())
        );
    }

    private MessageDtos.ReplyPreview replyPreview(Long messageId, String senderNickname, String contentPreview) {
        if (messageId == null || senderNickname == null || contentPreview == null) {
            return null;
        }
        return new MessageDtos.ReplyPreview(messageId, senderNickname, contentPreview);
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

    private boolean isGroupDeletedFor(GroupMessage message, User currentUser) {
        return parseDeletedByUsers(message.getDeletedByUserIds()).contains(currentUser.getId());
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

    private String joinDeletedByUsers(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return null;
        }
        return userIds.stream().map(String::valueOf).reduce((left, right) -> left + "," + right).orElse(null);
    }
}
