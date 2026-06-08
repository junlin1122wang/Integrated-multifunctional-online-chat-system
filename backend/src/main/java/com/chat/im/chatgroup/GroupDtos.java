package com.chat.im.chatgroup;

import com.chat.im.common.enums.GroupJoinRelationStatus;
import com.chat.im.common.enums.GroupJoinRequestStatus;
import com.chat.im.common.enums.GroupStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class GroupDtos {

    private GroupDtos() {
    }

    public record CreateGroupRequest(
        @NotBlank(message = "Group name is required")
        String groupName,
        String groupAvatar,
        String notice,
        List<Long> memberIds
    ) {
    }

    public record InviteMemberRequest(@NotNull(message = "User id is required") Long userId) {
    }

    public record CreateJoinRequestRequest(
        @NotBlank(message = "Verify message is required")
        @Size(max = 255, message = "Verify message is too long")
        String verifyMessage
    ) {
    }

    public record UpdateNoticeRequest(@NotBlank(message = "Notice is required") String notice) {
    }

    public record UpdateAvatarRequest(String groupAvatar) {
    }

    public record MuteMemberRequest(
        @NotNull(message = "User id is required")
        Long userId,
        @NotNull(message = "Mute minutes is required")
        Integer muteMinutes
    ) {
    }

    public record KickMemberRequest(
        @NotNull(message = "User id is required")
        Long userId
    ) {
    }

    public record UpdateGroupNicknameRequest(
        @NotNull(message = "User id is required")
        Long userId,
        @NotBlank(message = "Group nickname is required")
        String groupNickname
    ) {
    }

    public record UpdateMemberRoleRequest(
        @NotBlank(message = "Role is required")
        String role
    ) {
    }

    public record TransferOwnerRequest(
        @NotNull(message = "Target user id is required")
        Long targetUserId
    ) {
    }

    public record GroupResponse(
        Long id,
        Long conversationId,
        String groupName,
        String groupAvatar,
        String notice,
        Long ownerId,
        GroupStatus status,
        LocalDateTime disbandedAt
    ) {
    }

    public record GroupSearchRow(
        Long id,
        Long conversationId,
        String groupName,
        String groupAvatar,
        String notice,
        Long ownerId,
        String ownerNickname,
        Long memberCount,
        GroupJoinRelationStatus relationStatus
    ) {
    }

    public record GroupJoinRequestRow(
        Long id,
        Long groupId,
        String groupName,
        Long applicantUserId,
        String applicantUsername,
        String applicantNickname,
        String applicantAvatarUrl,
        String verifyMessage,
        GroupJoinRequestStatus status,
        LocalDateTime createdAt,
        LocalDateTime reviewedAt,
        Long reviewedByUserId,
        String reviewedByNickname
    ) {
    }

    public record OutgoingGroupJoinRequestRow(
        Long id,
        Long groupId,
        Long conversationId,
        String groupName,
        String groupAvatar,
        String ownerNickname,
        String verifyMessage,
        GroupJoinRequestStatus status,
        LocalDateTime createdAt,
        LocalDateTime reviewedAt,
        Long reviewedByUserId,
        String reviewedByNickname
    ) {
    }

    public record GroupMemberRow(
        Long userId,
        String username,
        String nickname,
        String groupNickname,
        String avatarUrl,
        String role,
        LocalDateTime muteEndTime
    ) {
    }

    public record GroupCheckInSummary(
        Long groupId,
        LocalDate checkInDate,
        boolean checkedInToday,
        Integer streakDays,
        Integer todayCount,
        List<GroupCheckInRow> todayMembers
    ) {
    }

    public record GroupCheckInRow(
        Long userId,
        String username,
        String nickname,
        String groupNickname,
        String avatarUrl,
        LocalDateTime checkInTime,
        Integer streakDays
    ) {
    }

    public record CreatePollRequest(
        @NotBlank(message = "Question is required")
        @Size(max = 120, message = "Question is too long")
        String question,
        @NotNull(message = "Options are required")
        List<String> options,
        boolean multipleChoice
    ) {
    }

    public record VotePollRequest(
        @NotNull(message = "Option ids are required")
        List<Long> optionIds
    ) {
    }

    public record GroupPollRow(
        Long id,
        String question,
        boolean multipleChoice,
        boolean closed,
        LocalDateTime createdAt,
        String creatorNickname,
        Integer totalVotes,
        boolean votedByCurrentUser,
        List<Long> myOptionIds,
        List<GroupPollOptionRow> options
    ) {
    }

    public record GroupPollOptionRow(
        Long id,
        String optionText,
        Integer voteCount
    ) {
    }

    public record EssenceOperator(
        Long userId,
        String nickname
    ) {
    }

    public record GroupEssenceRow(
        Long messageId,
        Long conversationId,
        String contentType,
        String content,
        com.chat.im.message.MessageDtos.SenderView sender,
        LocalDateTime sendTime,
        EssenceOperator essenceSetBy,
        LocalDateTime essenceSetAt
    ) {
    }

    public record GroupChatSummaryListItem(
        Long id,
        Long groupId,
        Long conversationId,
        String groupNameSnapshot,
        String scopeLabel,
        Integer messageCount,
        LocalDateTime rangeStart,
        LocalDateTime rangeEnd,
        LocalDateTime createdAt,
        String createdByNickname
    ) {
    }

    public record GroupChatSummaryDetail(
        Long id,
        Long groupId,
        Long conversationId,
        String groupNameSnapshot,
        String scopeLabel,
        Integer messageCount,
        LocalDateTime rangeStart,
        LocalDateTime rangeEnd,
        LocalDateTime createdAt,
        String createdByNickname,
        String content
    ) {
    }
}
