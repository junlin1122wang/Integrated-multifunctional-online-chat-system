package com.chat.im.friend;

import com.chat.im.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/friends")
@RequiredArgsConstructor
public class FriendController {

    private final FriendService friendService;

    @GetMapping("/groups")
    public ApiResponse<List<FriendDtos.FriendGroupResponse>> groups() {
        return ApiResponse.ok(friendService.currentUserGroups());
    }

    @PostMapping("/groups")
    public ApiResponse<FriendDtos.FriendGroupResponse> createGroup(
        @Valid @RequestBody FriendDtos.CreateFriendGroupRequest request
    ) {
        return ApiResponse.ok("Friend group created", friendService.createFriendGroup(request));
    }

    @PatchMapping("/groups/{groupId}")
    public ApiResponse<FriendDtos.FriendGroupResponse> renameGroup(
        @PathVariable Long groupId,
        @Valid @RequestBody FriendDtos.RenameFriendGroupRequest request
    ) {
        return ApiResponse.ok("Friend group updated", friendService.renameFriendGroup(groupId, request));
    }

    @DeleteMapping("/groups/{groupId}")
    public ApiResponse<Void> deleteGroup(@PathVariable Long groupId) {
        friendService.deleteFriendGroup(groupId);
        return ApiResponse.okMessage("Friend group deleted");
    }

    @GetMapping
    public ApiResponse<List<FriendDtos.FriendResponse>> friends() {
        return ApiResponse.ok(friendService.currentUserFriends());
    }

    @PostMapping("/requests")
    public ApiResponse<Void> sendRequest(@Valid @RequestBody FriendDtos.SendFriendRequestRequest request) {
        friendService.sendFriendRequest(request);
        return ApiResponse.okMessage("Friend request sent");
    }

    @GetMapping("/requests")
    public ApiResponse<List<FriendDtos.FriendRequestResponse>> requests() {
        return ApiResponse.ok(friendService.currentUserRequests());
    }

    @GetMapping("/requests/outgoing")
    public ApiResponse<List<FriendDtos.SentFriendRequestResponse>> outgoingRequests() {
        return ApiResponse.ok(friendService.currentUserOutgoingRequests());
    }

    @PostMapping("/requests/{requestId}/accept")
    public ApiResponse<Void> accept(@PathVariable Long requestId) {
        friendService.acceptRequest(requestId);
        return ApiResponse.okMessage("Friend request accepted");
    }

    @PostMapping("/requests/{requestId}/reject")
    public ApiResponse<Void> reject(@PathVariable Long requestId) {
        friendService.rejectRequest(requestId);
        return ApiResponse.okMessage("Friend request rejected");
    }

    @PostMapping("/requests/{requestId}/ignore")
    public ApiResponse<Void> ignore(@PathVariable Long requestId) {
        friendService.ignoreRequest(requestId);
        return ApiResponse.okMessage("Friend request ignored");
    }

    @PatchMapping("/{friendshipId}/group")
    public ApiResponse<FriendDtos.FriendResponse> moveGroup(
        @PathVariable Long friendshipId,
        @Valid @RequestBody FriendDtos.MoveFriendGroupRequest request
    ) {
        return ApiResponse.ok("Friend group updated", friendService.moveFriendToGroup(friendshipId, request));
    }

    @PatchMapping("/{friendshipId}/remark")
    public ApiResponse<FriendDtos.FriendResponse> updateRemark(
        @PathVariable Long friendshipId,
        @Valid @RequestBody FriendDtos.UpdateFriendRemarkRequest request
    ) {
        return ApiResponse.ok("Friend remark updated", friendService.updateFriendRemark(friendshipId, request));
    }

    @PatchMapping("/{friendshipId}/special-care")
    public ApiResponse<FriendDtos.FriendResponse> updateSpecialCare(
        @PathVariable Long friendshipId,
        @RequestBody FriendDtos.UpdateSpecialCareRequest request
    ) {
        return ApiResponse.ok("Friend special care updated", friendService.updateSpecialCare(friendshipId, request));
    }

    @PostMapping("/{friendshipId}/block")
    public ApiResponse<FriendDtos.FriendResponse> block(@PathVariable Long friendshipId) {
        return ApiResponse.ok("Friend blocked", friendService.blockFriend(friendshipId));
    }

    @PostMapping("/{friendshipId}/unblock")
    public ApiResponse<FriendDtos.FriendResponse> unblock(@PathVariable Long friendshipId) {
        return ApiResponse.ok("Friend unblocked", friendService.unblockFriend(friendshipId));
    }

    @DeleteMapping("/{friendshipId}")
    public ApiResponse<Void> delete(@PathVariable Long friendshipId) {
        friendService.deleteFriend(friendshipId);
        return ApiResponse.okMessage("Friend deleted");
    }
}
