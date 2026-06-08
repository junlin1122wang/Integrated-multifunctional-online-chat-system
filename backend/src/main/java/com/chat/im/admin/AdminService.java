package com.chat.im.admin;

import com.chat.im.chatgroup.ChatGroup;
import com.chat.im.chatgroup.ChatGroupRepository;
import com.chat.im.chatgroup.GroupJoinRequestRepository;
import com.chat.im.chatgroup.GroupMemberRepository;
import com.chat.im.common.enums.RoleName;
import com.chat.im.common.enums.UserStatus;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.conversation.ConversationService;
import com.chat.im.message.GroupMessageRepository;
import com.chat.im.message.MessageService;
import com.chat.im.message.PrivateMessageRepository;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import com.chat.im.user.UserService;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserService userService;
    private final UserRepository userRepository;
    private final AdminAuditLogRepository adminAuditLogRepository;
    private final MessageService messageService;
    private final ChatGroupRepository chatGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupJoinRequestRepository groupJoinRequestRepository;
    private final ConversationService conversationService;
    private final PrivateMessageRepository privateMessageRepository;
    private final GroupMessageRepository groupMessageRepository;

    @Transactional
    public AdminDtos.AdminActionResponse disableUser(Long userId) {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        User target = userService.requireUser(userId);
        if (target.getRole() == RoleName.ADMIN) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cannot disable admin user");
        }
        target.setStatus(UserStatus.DISABLED);

        logAction(admin, "DISABLE_USER", "USER", String.valueOf(userId), "Disabled user " + target.getUsername());

        return new AdminDtos.AdminActionResponse(userId, "DISABLED");
    }

    @Transactional
    public AdminDtos.AdminActionResponse enableUser(Long userId) {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        User target = userService.requireUser(userId);
        if (target.getRole() == RoleName.ADMIN) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cannot modify admin user");
        }
        target.setStatus(UserStatus.OFFLINE);
        logAction(admin, "ENABLE_USER", "USER", String.valueOf(userId), "Enabled user " + target.getUsername());
        return new AdminDtos.AdminActionResponse(userId, "OFFLINE");
    }

    @Transactional
    public AdminDtos.AdminActionResponse deleteMessage(Long messageId) {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        messageService.deleteMessageByAdmin(messageId);
        logAction(admin, "DELETE_MESSAGE", "MESSAGE", String.valueOf(messageId), "Deleted message " + messageId);
        return new AdminDtos.AdminActionResponse(messageId, "DELETED");
    }

    @Transactional
    public AdminDtos.AdminActionResponse deleteGroup(Long groupId) {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        ChatGroup group = chatGroupRepository.findById(groupId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Group not found"));
        groupJoinRequestRepository.deleteByGroupId(groupId);
        groupMemberRepository.deleteByGroupId(groupId);
        chatGroupRepository.delete(group);
        conversationService.deleteConversation(group.getConversation());
        logAction(admin, "DELETE_GROUP", "GROUP", String.valueOf(groupId), "Deleted group " + group.getGroupName());
        return new AdminDtos.AdminActionResponse(groupId, "DELETED");
    }

    @Transactional(readOnly = true)
    public List<AdminDtos.AdminUserRow> listUsers() {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        return userRepository.findAll().stream()
            .map(user -> new AdminDtos.AdminUserRow(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                user.getEmail(),
                user.getPhone(),
                user.getStatus().name(),
                user.getRole().name(),
                user.getLoginCount()))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminDtos.AdminLogRow> listLogs() {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        return adminAuditLogRepository.findTop100ByOrderByCreatedAtDesc().stream()
            .map(log -> new AdminDtos.AdminLogRow(
                log.getId(),
                log.getAction(),
                log.getTargetType(),
                log.getTargetId(),
                log.getDetails(),
                log.getAdmin().getUsername(),
                String.valueOf(log.getCreatedAt())))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminDtos.AdminMessageRow> listMessages() {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        List<AdminDtos.AdminMessageRow> privateMessages = privateMessageRepository.findAll().stream()
            .map(message -> new AdminDtos.AdminMessageRow(
                message.getId(),
                message.getConversation().getId(),
                null,
                message.getContentType(),
                message.getContent(),
                message.isRecallFlag(),
                message.getFromUser().getUsername(),
                message.getSendTime()))
            .toList();
        List<AdminDtos.AdminMessageRow> groupMessages = groupMessageRepository.findAll().stream()
            .map(message -> new AdminDtos.AdminMessageRow(
                message.getId(),
                message.getConversation().getId(),
                message.getGroup().getId(),
                message.getContentType(),
                message.getContent(),
                message.isRecallFlag(),
                message.getFromUser().getUsername(),
                message.getSendTime()))
            .toList();
        return java.util.stream.Stream.concat(privateMessages.stream(), groupMessages.stream())
            .sorted(Comparator.comparing(AdminDtos.AdminMessageRow::sendTime, Comparator.nullsLast(Comparator.reverseOrder())))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminDtos.AdminGroupRow> listGroups() {
        User admin = userService.requireUser(SecurityUtils.currentUser().getId());
        ensureAdmin(admin);
        return chatGroupRepository.findAll().stream()
            .sorted(Comparator.comparing(ChatGroup::getId, Comparator.reverseOrder()))
            .map(group -> new AdminDtos.AdminGroupRow(
                group.getId(),
                group.getConversation().getId(),
                group.getGroupName(),
                group.getGroupAvatar(),
                group.getNotice(),
                group.getOwner().getUsername()))
            .toList();
    }

    private void ensureAdmin(User admin) {
        if (admin.getRole() != RoleName.ADMIN) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Admin access required");
        }
    }

    private void logAction(User admin, String action, String targetType, String targetId, String details) {
        AdminAuditLog log = new AdminAuditLog();
        log.setAdmin(admin);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setDetails(details);
        adminAuditLogRepository.save(log);
    }
}
