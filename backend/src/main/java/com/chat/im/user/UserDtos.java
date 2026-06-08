package com.chat.im.user;

import com.chat.im.common.enums.FriendRelationStatus;
import com.chat.im.common.enums.MomentVisibilityWindow;
import com.chat.im.common.enums.RoleName;
import com.chat.im.common.enums.UserStatus;
import jakarta.validation.constraints.Size;

public final class UserDtos {

    private UserDtos() {
    }

    public record UserProfileResponse(
        Long id,
        String username,
        String nickname,
        String email,
        String phone,
        String avatarUrl,
        String signature,
        String qzoneUrl,
        Integer loginCount,
        UserStatus status,
        RoleName role,
        MomentVisibilityWindow momentVisibilityWindow
    ) {
    }

    public record UpdateProfileRequest(
        @Size(max = 80, message = "Nickname is too long")
        String nickname,
        @Size(max = 255, message = "Avatar URL is too long")
        String avatarUrl,
        @Size(max = 255, message = "Signature is too long")
        String signature,
        @Size(max = 255, message = "Qzone URL is too long")
        String qzoneUrl,
        UserStatus status,
        MomentVisibilityWindow momentVisibilityWindow
    ) {
    }

    public record UserSearchRow(
        Long id,
        String username,
        String nickname,
        String avatarUrl,
        String signature,
        Long commonGroupCount,
        FriendRelationStatus relationStatus
    ) {
    }
}
