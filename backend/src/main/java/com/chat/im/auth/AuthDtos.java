package com.chat.im.auth;

import com.chat.im.common.enums.MomentVisibilityWindow;
import com.chat.im.common.enums.RoleName;
import com.chat.im.common.enums.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
        @NotBlank(message = "Username is required")
        @Size(min = 3, max = 50, message = "Username length must be between 3 and 50")
        String username,
        String email,
        String phone,
        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 64, message = "Password length must be between 8 and 64")
        String password,
        @NotBlank(message = "Nickname is required")
        @Size(max = 80, message = "Nickname is too long")
        String nickname
    ) {
    }

    public record LoginRequest(
        @NotBlank(message = "Username is required")
        String username,
        @NotBlank(message = "Password is required")
        String password
    ) {
    }

    public record AuthUserView(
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

    public record AuthResponse(String token, AuthUserView user) {
    }
}
