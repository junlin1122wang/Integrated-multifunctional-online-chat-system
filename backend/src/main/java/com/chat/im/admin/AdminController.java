package com.chat.im.admin;

import com.chat.im.common.api.ApiResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    @GetMapping("/users")
    public ApiResponse<List<AdminDtos.AdminUserRow>> users() {
        return ApiResponse.ok(adminService.listUsers());
    }

    @GetMapping("/logs")
    public ApiResponse<List<AdminDtos.AdminLogRow>> logs() {
        return ApiResponse.ok(adminService.listLogs());
    }

    @GetMapping("/messages")
    public ApiResponse<List<AdminDtos.AdminMessageRow>> messages() {
        return ApiResponse.ok(adminService.listMessages());
    }

    @GetMapping("/groups")
    public ApiResponse<List<AdminDtos.AdminGroupRow>> groups() {
        return ApiResponse.ok(adminService.listGroups());
    }

    @PostMapping("/users/{userId}/disable")
    public ApiResponse<AdminDtos.AdminActionResponse> disable(@PathVariable Long userId) {
        return ApiResponse.ok("User disabled", adminService.disableUser(userId));
    }

    @PostMapping("/users/{userId}/enable")
    public ApiResponse<AdminDtos.AdminActionResponse> enable(@PathVariable Long userId) {
        return ApiResponse.ok("User enabled", adminService.enableUser(userId));
    }

    @DeleteMapping("/messages/{messageId}")
    public ApiResponse<AdminDtos.AdminActionResponse> deleteMessage(@PathVariable Long messageId) {
        return ApiResponse.ok("Message deleted", adminService.deleteMessage(messageId));
    }

    @DeleteMapping("/groups/{groupId}")
    public ApiResponse<AdminDtos.AdminActionResponse> deleteGroup(@PathVariable Long groupId) {
        return ApiResponse.ok("Group deleted", adminService.deleteGroup(groupId));
    }
}
