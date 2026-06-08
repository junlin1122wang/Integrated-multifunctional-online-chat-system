package com.chat.im.user;

import com.chat.im.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public ApiResponse<UserDtos.UserProfileResponse> me() {
        return ApiResponse.ok(userService.currentProfile());
    }

    @GetMapping("/search")
    public ApiResponse<List<UserDtos.UserSearchRow>> search(
        @RequestParam String keyword,
        @RequestParam(required = false) Integer limit
    ) {
        return ApiResponse.ok(userService.searchUsers(keyword, limit));
    }

    @PatchMapping("/me")
    public ApiResponse<UserDtos.UserProfileResponse> update(@Valid @RequestBody UserDtos.UpdateProfileRequest request) {
        return ApiResponse.ok("Updated successfully", userService.updateProfile(request));
    }
}
