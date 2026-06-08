package com.chat.im.admin;

import com.chat.im.common.enums.ContentType;
import java.time.LocalDateTime;

public final class AdminDtos {

    private AdminDtos() {
    }

    public record AdminActionResponse(Long targetId, String status) {
    }

    public record AdminUserRow(
        Long id,
        String username,
        String nickname,
        String email,
        String phone,
        String status,
        String role,
        Integer loginCount
    ) {
    }

    public record AdminLogRow(
        Long id,
        String action,
        String targetType,
        String targetId,
        String details,
        String adminUsername,
        String createdAt
    ) {
    }

    public record AdminMessageRow(
        Long id,
        Long conversationId,
        Long groupId,
        ContentType contentType,
        String content,
        boolean recalled,
        String senderUsername,
        LocalDateTime sendTime
    ) {
    }

    public record AdminGroupRow(
        Long id,
        Long conversationId,
        String groupName,
        String groupAvatar,
        String notice,
        String ownerUsername
    ) {
    }
}
