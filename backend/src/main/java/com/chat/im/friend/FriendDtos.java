package com.chat.im.friend;

import com.chat.im.common.enums.FriendRequestStatus;
import com.chat.im.common.enums.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class FriendDtos {

    private FriendDtos() {
    }

    public record SendFriendRequestRequest(
        @NotBlank(message = "Target username is required")
        String targetUsername,
        @NotBlank(message = "Verify message is required")
        String verifyMessage
    ) {
    }

    public record FriendRequestResponse(
        Long id,
        String fromUsername,
        String fromNickname,
        String verifyMessage,
        FriendRequestStatus status
    ) {
    }

    public record SentFriendRequestResponse(
        Long id,
        Long targetUserId,
        String targetUsername,
        String targetNickname,
        String targetAvatarUrl,
        String verifyMessage,
        FriendRequestStatus status,
        java.time.LocalDateTime createdAt
    ) {
    }

    public record FriendGroupResponse(Long id, String groupName, Integer sortOrder) {
    }

    public record CreateFriendGroupRequest(
        @NotBlank(message = "Group name is required")
        @Size(max = 60, message = "Group name is too long")
        String groupName,
        Integer sortOrder
    ) {
    }

    public record RenameFriendGroupRequest(
        @NotBlank(message = "Group name is required")
        @Size(max = 60, message = "Group name is too long")
        String groupName
    ) {
    }

    public record MoveFriendGroupRequest(
        @NotNull(message = "Group id is required")
        Long groupId
    ) {
    }

    public record UpdateFriendRemarkRequest(
        @Size(max = 120, message = "Remark is too long")
        String remark
    ) {
    }

    public record UpdateSpecialCareRequest(boolean enabled) {
    }

    public record FriendResponse(
        Long friendshipId,
        Long userId,
        String username,
        String nickname,
        String avatarUrl,
        String signature,
        UserStatus status,
        String remark,
        boolean blocked,
        boolean specialCare,
        Long groupId,
        String groupName,
        Long commonGroupCount,
        String qzoneUrl
    ) {
    }
}
