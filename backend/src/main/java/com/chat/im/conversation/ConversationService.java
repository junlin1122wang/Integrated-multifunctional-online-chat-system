package com.chat.im.conversation;

import com.chat.im.chatgroup.ChatGroupRepository;
import com.chat.im.common.enums.ContentType;
import com.chat.im.common.enums.ConversationType;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.message.ConversationPreviewService;
import com.chat.im.message.GroupMessageRepository;
import com.chat.im.message.MessageReceiptRepository;
import com.chat.im.message.PrivateMessageRepository;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import com.chat.im.websocket.WsEventPublisher;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository conversationMemberRepository;
    private final UserService userService;
    private final PrivateMessageRepository privateMessageRepository;
    private final GroupMessageRepository groupMessageRepository;
    private final MessageReceiptRepository messageReceiptRepository;
    private final ChatGroupRepository chatGroupRepository;
    private final WsEventPublisher wsEventPublisher;
    private final ConversationPreviewService conversationPreviewService;

    @Transactional
    public Conversation createPrivateConversation(User left, User right) {
        String key = privateConversationKey(left.getId(), right.getId());
        return conversationRepository.findByConversationKey(key).orElseGet(() -> {
            Conversation conversation = new Conversation();
            conversation.setConversationKey(key);
            conversation.setType(ConversationType.PRIVATE);
            Conversation saved = conversationRepository.save(conversation);

            ConversationMember leftMember = new ConversationMember();
            leftMember.setConversation(saved);
            leftMember.setUser(left);
            conversationMemberRepository.save(leftMember);

            ConversationMember rightMember = new ConversationMember();
            rightMember.setConversation(saved);
            rightMember.setUser(right);
            conversationMemberRepository.save(rightMember);
            return saved;
        });
    }

    @Transactional
    public Conversation createGroupConversation(String title, String avatarUrl) {
        Conversation conversation = new Conversation();
        conversation.setConversationKey("group:" + System.nanoTime());
        conversation.setType(ConversationType.GROUP);
        conversation.setTitle(title);
        conversation.setAvatarUrl(avatarUrl);
        return conversationRepository.save(conversation);
    }

    @Transactional
    public void ensureMember(Conversation conversation, User user) {
        conversationMemberRepository.findByConversationIdAndUser(conversation.getId(), user)
            .orElseGet(() -> {
                ConversationMember member = new ConversationMember();
                member.setConversation(conversation);
                member.setUser(user);
                return conversationMemberRepository.save(member);
            });
    }

    @Transactional(readOnly = true)
    public List<ConversationDtos.ConversationResponse> listCurrentUserConversations() {
        User user = userService.requireUser(SecurityUtils.currentUser().getId());
        return conversationMemberRepository.findByUserOrderByConversationLastMessageTimeDesc(user)
            .stream()
            .map(member -> new ConversationRow(member, toConversationResponse(member, user)))
            .sorted(Comparator.comparing((ConversationRow row) -> row.member().isPinned()).reversed()
                .thenComparing(row -> row.member().getPinnedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(
                    row -> row.response().lastMessageTime(),
                    Comparator.nullsLast(Comparator.reverseOrder())))
            .map(ConversationRow::response)
            .toList();
    }

    @Transactional
    public void markConversationRead(Long conversationId) {
        User user = userService.requireUser(SecurityUtils.currentUser().getId());
        markConversationRead(conversationId, user, null);
    }

    @Transactional
    public void markConversationRead(Long conversationId, User user, Long lastReadMessageId) {
        ConversationMember member = requireMember(conversationId, user);
        member.setUnreadCount(0L);
        member.setLastReadAt(LocalDateTime.now());
        Long resolvedLastReadMessageId = lastReadMessageId != null
            ? lastReadMessageId
            : member.getConversation().getLastMessageId();
        member.setLastReadMessageId(resolvedLastReadMessageId);
    }

    public Conversation requireConversation(Long conversationId) {
        return conversationRepository.findById(conversationId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Conversation not found"));
    }

    public ConversationMember requireMember(Long conversationId, User user) {
        return conversationMemberRepository.findByConversationIdAndUser(conversationId, user)
            .orElseThrow(() -> new BusinessException(HttpStatus.FORBIDDEN, "You are not a conversation member"));
    }

    public List<ConversationMember> members(Long conversationId) {
        return conversationMemberRepository.findByConversationId(conversationId);
    }

    @Transactional
    public ConversationDtos.ConversationResponse pinConversation(Long conversationId, boolean pinned) {
        User user = userService.requireUser(SecurityUtils.currentUser().getId());
        ConversationMember member = requireMember(conversationId, user);
        member.setPinned(pinned);
        member.setPinnedAt(pinned ? LocalDateTime.now() : null);
        return toConversationResponse(member, user);
    }

    @Transactional
    public void removeMember(Conversation conversation, User user) {
        conversationMemberRepository.deleteByConversationIdAndUserId(conversation.getId(), user.getId());
    }

    @Transactional
    public void deletePrivateConversation(User left, User right) {
        conversationRepository.findByConversationKey(privateConversationKey(left.getId(), right.getId()))
            .ifPresent(this::deleteConversation);
    }

    @Transactional
    public void deleteConversation(Conversation conversation) {
        messageReceiptRepository.deleteByMessageConversationId(conversation.getId());
        privateMessageRepository.deleteByConversationId(conversation.getId());
        groupMessageRepository.deleteByConversationId(conversation.getId());
        conversationMemberRepository.deleteByConversationId(conversation.getId());
        conversationRepository.delete(conversation);
    }

    @Transactional
    public void touchConversation(Conversation conversation, Long messageId, ContentType contentType, String preview) {
        conversation.setLastMessageId(messageId);
        conversation.setLastMessageType(contentType);
        conversation.setLastMessagePreview(preview);
        conversation.setLastMessageTime(LocalDateTime.now());
    }

    public void publishConversationUpdated(Conversation conversation, Object payload) {
        wsEventPublisher.publishConversationEvent(com.chat.im.common.enums.WsEventType.CONVERSATION_UPDATED, conversation.getId(), payload);
    }

    public String privateConversationKey(Long leftUserId, Long rightUserId) {
        long min = Math.min(leftUserId, rightUserId);
        long max = Math.max(leftUserId, rightUserId);
        return "private:" + min + ":" + max;
    }

    private ConversationDtos.ConversationResponse toConversationResponse(ConversationMember member, User currentUser) {
        Conversation conversation = member.getConversation();
        ConversationPreviewService.ConversationSnapshot snapshot = conversationPreviewService.resolveForUser(conversation, currentUser);
        String title = conversation.getTitle();
        String avatarUrl = conversation.getAvatarUrl();
        Long groupId = null;
        String notice = null;
        com.chat.im.common.enums.GroupStatus groupStatus = null;
        LocalDateTime groupDisbandedAt = null;
        Long privatePeerUserId = null;
        String privatePeerUsername = null;
        String privatePeerNickname = null;
        if (conversation.getType() == ConversationType.PRIVATE) {
            List<ConversationMember> members = conversationMemberRepository.findByConversationId(conversation.getId());
            User otherUser = members.stream()
                .map(ConversationMember::getUser)
                .filter(candidate -> !candidate.getId().equals(currentUser.getId()))
                .findFirst()
                .orElse(currentUser);
            title = otherUser.getNickname();
            avatarUrl = otherUser.getAvatarUrl();
            privatePeerUserId = otherUser.getId();
            privatePeerUsername = otherUser.getUsername();
            privatePeerNickname = otherUser.getNickname();
        } else {
            var group = chatGroupRepository.findByConversationId(conversation.getId()).orElse(null);
            if (group != null) {
                groupId = group.getId();
                notice = group.getNotice();
                groupStatus = group.getStatus();
                groupDisbandedAt = group.getDisbandedAt();
            }
        }
        return new ConversationDtos.ConversationResponse(
            conversation.getId(),
            conversation.getType(),
            title,
            avatarUrl,
            snapshot.preview(),
            snapshot.contentType(),
            member.getUnreadCount(),
            snapshot.sendTime(),
            groupId,
            notice,
            groupStatus,
            groupDisbandedAt,
            member.isPinned(),
            privatePeerUserId,
            privatePeerUsername,
            privatePeerNickname);
    }

    private record ConversationRow(
        ConversationMember member,
        ConversationDtos.ConversationResponse response
    ) {
    }
}
