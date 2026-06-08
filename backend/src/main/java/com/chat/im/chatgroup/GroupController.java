package com.chat.im.chatgroup;

import com.chat.im.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class GroupController {

    private final GroupService groupService;
    private final GroupChatSummaryService groupChatSummaryService;

    @PostMapping
    public ApiResponse<GroupDtos.GroupResponse> create(@Valid @RequestBody GroupDtos.CreateGroupRequest request) {
        return ApiResponse.ok("Group created", groupService.createGroup(request));
    }

    @GetMapping("/search")
    public ApiResponse<List<GroupDtos.GroupSearchRow>> search(
        @RequestParam String keyword,
        @RequestParam(required = false) Integer limit
    ) {
        return ApiResponse.ok(groupService.searchGroups(keyword, limit));
    }

    @GetMapping("/join-requests/incoming")
    public ApiResponse<List<GroupDtos.GroupJoinRequestRow>> incomingJoinRequests() {
        return ApiResponse.ok(groupService.listIncomingJoinRequests());
    }

    @GetMapping("/join-requests/outgoing")
    public ApiResponse<List<GroupDtos.OutgoingGroupJoinRequestRow>> outgoingJoinRequests() {
        return ApiResponse.ok(groupService.listOutgoingJoinRequests());
    }

    @PostMapping("/join-requests/{requestId}/approve")
    public ApiResponse<GroupDtos.GroupJoinRequestRow> approveJoinRequest(@PathVariable Long requestId) {
        return ApiResponse.ok("Join request approved", groupService.approveJoinRequest(requestId));
    }

    @PostMapping("/join-requests/{requestId}/reject")
    public ApiResponse<GroupDtos.GroupJoinRequestRow> rejectJoinRequest(@PathVariable Long requestId) {
        return ApiResponse.ok("Join request rejected", groupService.rejectJoinRequest(requestId));
    }

    @GetMapping("/{groupId}")
    public ApiResponse<GroupDtos.GroupResponse> detail(@PathVariable Long groupId) {
        return ApiResponse.ok(groupService.detail(groupId));
    }

    @GetMapping("/{groupId}/members")
    public ApiResponse<List<GroupDtos.GroupMemberRow>> members(@PathVariable Long groupId) {
        return ApiResponse.ok(groupService.listMembers(groupId));
    }

    @GetMapping("/{groupId}/join-requests")
    public ApiResponse<List<GroupDtos.GroupJoinRequestRow>> joinRequests(@PathVariable Long groupId) {
        return ApiResponse.ok(groupService.listJoinRequests(groupId));
    }

    @GetMapping("/{groupId}/check-ins/today")
    public ApiResponse<GroupDtos.GroupCheckInSummary> todayCheckIns(@PathVariable Long groupId) {
        return ApiResponse.ok(groupService.todayCheckIns(groupId));
    }

    @GetMapping("/{groupId}/polls")
    public ApiResponse<List<GroupDtos.GroupPollRow>> polls(@PathVariable Long groupId) {
        return ApiResponse.ok(groupService.listPolls(groupId));
    }

    @GetMapping("/{groupId}/essences")
    public ApiResponse<List<GroupDtos.GroupEssenceRow>> essences(@PathVariable Long groupId) {
        return ApiResponse.ok(groupService.listEssences(groupId));
    }

    @GetMapping("/{groupId}/summaries")
    public ApiResponse<List<GroupDtos.GroupChatSummaryListItem>> summaries(@PathVariable Long groupId) {
        return ApiResponse.ok(groupChatSummaryService.listSummaries(groupId));
    }

    @GetMapping("/{groupId}/summaries/{summaryId}")
    public ApiResponse<GroupDtos.GroupChatSummaryDetail> summaryDetail(
        @PathVariable Long groupId,
        @PathVariable Long summaryId
    ) {
        return ApiResponse.ok(groupChatSummaryService.detail(groupId, summaryId));
    }

    @PostMapping("/{groupId}/invite")
    public ApiResponse<GroupDtos.GroupResponse> invite(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.InviteMemberRequest request
    ) {
        return ApiResponse.ok("Member invited", groupService.inviteMember(groupId, request));
    }

    @PostMapping("/{groupId}/join-requests")
    public ApiResponse<GroupDtos.GroupJoinRequestRow> createJoinRequest(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.CreateJoinRequestRequest request
    ) {
        return ApiResponse.ok("Join request created", groupService.createJoinRequest(groupId, request));
    }

    @PostMapping("/{groupId}/join-requests/cancel")
    public ApiResponse<GroupDtos.OutgoingGroupJoinRequestRow> cancelJoinRequest(@PathVariable Long groupId) {
        return ApiResponse.ok("Join request canceled", groupService.cancelJoinRequest(groupId));
    }

    @PostMapping("/{groupId}/check-ins")
    public ApiResponse<GroupDtos.GroupCheckInSummary> checkIn(@PathVariable Long groupId) {
        return ApiResponse.ok("Check-in completed", groupService.checkIn(groupId));
    }

    @PostMapping("/{groupId}/polls")
    public ApiResponse<GroupDtos.GroupPollRow> createPoll(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.CreatePollRequest request
    ) {
        return ApiResponse.ok("Poll created", groupService.createPoll(groupId, request));
    }

    @PostMapping("/{groupId}/polls/{pollId}/vote")
    public ApiResponse<GroupDtos.GroupPollRow> vote(
        @PathVariable Long groupId,
        @PathVariable Long pollId,
        @Valid @RequestBody GroupDtos.VotePollRequest request
    ) {
        return ApiResponse.ok("Vote submitted", groupService.vote(groupId, pollId, request));
    }

    @PostMapping("/{groupId}/essences/{messageId}")
    public ApiResponse<GroupDtos.GroupEssenceRow> markEssence(
        @PathVariable Long groupId,
        @PathVariable Long messageId
    ) {
        return ApiResponse.ok("Essence message created", groupService.markEssence(groupId, messageId));
    }

    @PostMapping("/{groupId}/summaries")
    public ApiResponse<GroupDtos.GroupChatSummaryDetail> createSummary(@PathVariable Long groupId) {
        return ApiResponse.ok("Group chat summary created", groupChatSummaryService.generateSummary(groupId));
    }

    @DeleteMapping("/{groupId}/essences/{messageId}")
    public ApiResponse<Void> clearEssence(
        @PathVariable Long groupId,
        @PathVariable Long messageId
    ) {
        groupService.clearEssence(groupId, messageId);
        return ApiResponse.okMessage("Essence message removed");
    }

    @PatchMapping("/{groupId}/notice")
    public ApiResponse<GroupDtos.GroupResponse> updateNotice(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.UpdateNoticeRequest request
    ) {
        return ApiResponse.ok("Notice updated", groupService.updateNotice(groupId, request));
    }

    @PatchMapping("/{groupId}/avatar")
    public ApiResponse<GroupDtos.GroupResponse> updateAvatar(
        @PathVariable Long groupId,
        @RequestBody GroupDtos.UpdateAvatarRequest request
    ) {
        return ApiResponse.ok("Avatar updated", groupService.updateAvatar(groupId, request));
    }

    @PatchMapping("/{groupId}/members/nickname")
    public ApiResponse<List<GroupDtos.GroupMemberRow>> updateGroupNickname(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.UpdateGroupNicknameRequest request
    ) {
        return ApiResponse.ok("Group nickname updated", groupService.updateGroupNickname(groupId, request));
    }

    @PatchMapping("/{groupId}/members/{userId}/role")
    public ApiResponse<List<GroupDtos.GroupMemberRow>> updateMemberRole(
        @PathVariable Long groupId,
        @PathVariable Long userId,
        @Valid @RequestBody GroupDtos.UpdateMemberRoleRequest request
    ) {
        return ApiResponse.ok("Group member role updated", groupService.updateMemberRole(groupId, userId, request));
    }

    @PostMapping("/{groupId}/mute")
    public ApiResponse<GroupDtos.GroupResponse> mute(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.MuteMemberRequest request
    ) {
        return ApiResponse.ok("Member muted", groupService.muteMember(groupId, request));
    }

    @PostMapping("/{groupId}/kick")
    public ApiResponse<GroupDtos.GroupResponse> kick(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.KickMemberRequest request
    ) {
        return ApiResponse.ok("Member kicked", groupService.kickMember(groupId, request));
    }

    @PostMapping("/{groupId}/leave")
    public ApiResponse<Void> leave(@PathVariable Long groupId) {
        groupService.leaveGroup(groupId);
        return ApiResponse.okMessage("Left group successfully");
    }

    @PostMapping("/{groupId}/transfer-owner")
    public ApiResponse<GroupDtos.GroupResponse> transferOwner(
        @PathVariable Long groupId,
        @Valid @RequestBody GroupDtos.TransferOwnerRequest request
    ) {
        return ApiResponse.ok("Owner transferred", groupService.transferOwner(groupId, request));
    }

    @PostMapping("/{groupId}/disband")
    public ApiResponse<GroupDtos.GroupResponse> disband(@PathVariable Long groupId) {
        return ApiResponse.ok("Group disbanded", groupService.disbandGroup(groupId));
    }
}
