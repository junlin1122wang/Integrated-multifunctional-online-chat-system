package com.chat.im.chatgroup;

import com.chat.im.common.enums.GroupJoinRelationStatus;
import com.chat.im.common.enums.GroupJoinRequestStatus;
import com.chat.im.common.enums.GroupRole;
import com.chat.im.common.enums.GroupStatus;
import com.chat.im.common.enums.UserStatus;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.conversation.Conversation;
import com.chat.im.conversation.ConversationService;
import com.chat.im.message.GroupMessage;
import com.chat.im.message.GroupMessageRepository;
import com.chat.im.message.MessageDtos;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupService {

    private final ChatGroupRepository chatGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupJoinRequestRepository groupJoinRequestRepository;
    private final GroupCheckInRepository groupCheckInRepository;
    private final GroupPollRepository groupPollRepository;
    private final GroupPollOptionRepository groupPollOptionRepository;
    private final GroupPollVoteRepository groupPollVoteRepository;
    private final GroupMessageRepository groupMessageRepository;
    private final ConversationService conversationService;
    private final UserService userService;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Transactional
    public GroupDtos.GroupResponse createGroup(GroupDtos.CreateGroupRequest request) {
        User currentUser = currentUser();
        String groupName = request.groupName().trim();
        String notice = normalizeNullable(request.notice());
        Conversation conversation = conversationService.createGroupConversation(groupName, request.groupAvatar());

        ChatGroup group = new ChatGroup();
        group.setGroupName(groupName);
        group.setGroupAvatar(normalizeNullable(request.groupAvatar()));
        group.setNotice(notice);
        group.setOwner(currentUser);
        group.setConversation(conversation);
        ChatGroup saved = chatGroupRepository.save(group);

        addMember(saved, currentUser, GroupRole.OWNER);
        Set<Long> memberIds = request.memberIds() == null ? Set.of() : new LinkedHashSet<>(request.memberIds());
        for (Long memberId : memberIds) {
            if (!memberId.equals(currentUser.getId())) {
                User invitedUser = userService.requireUser(memberId);
                ensureActiveUser(invitedUser, "Cannot add disabled user to group");
                addMember(saved, invitedUser, GroupRole.MEMBER);
            }
        }
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.GroupSearchRow> searchGroups(String keyword, Integer limit) {
        User currentUser = currentUser();
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        if (normalizedKeyword.isEmpty()) {
            return List.of();
        }
        int resolvedLimit = limit == null || limit <= 0 ? 20 : Math.min(limit, 50);
        return chatGroupRepository.searchByGroupName(GroupStatus.ACTIVE, normalizedKeyword, PageRequest.of(0, resolvedLimit)).stream()
            .map(group -> new GroupDtos.GroupSearchRow(
                group.getId(),
                group.getConversation().getId(),
                group.getGroupName(),
                group.getGroupAvatar(),
                group.getNotice(),
                group.getOwner().getId(),
                group.getOwner().getNickname(),
                groupMemberRepository.countByGroupId(group.getId()),
                resolveGroupRelationStatus(group, currentUser)))
            .toList();
    }

    @Transactional
    public GroupDtos.GroupJoinRequestRow createJoinRequest(Long groupId, GroupDtos.CreateJoinRequestRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        ensureGroupActive(group);
        ensureActiveUser(currentUser, "Disabled user cannot join groups");
        if (groupMemberRepository.findByGroupIdAndUserId(groupId, currentUser.getId()).isPresent()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "You are already in this group");
        }
        if (groupJoinRequestRepository.existsByGroupIdAndApplicantIdAndStatus(groupId, currentUser.getId(), GroupJoinRequestStatus.PENDING)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "A pending join request already exists");
        }

        GroupJoinRequest joinRequest = new GroupJoinRequest();
        joinRequest.setGroup(group);
        joinRequest.setApplicant(currentUser);
        joinRequest.setVerifyMessage(request.verifyMessage().trim());
        return toJoinRequestRow(groupJoinRequestRepository.save(joinRequest));
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.OutgoingGroupJoinRequestRow> listOutgoingJoinRequests() {
        User currentUser = currentUser();
        return groupJoinRequestRepository.findByApplicantIdOrderByCreatedAtDesc(currentUser.getId()).stream()
            .map(this::toOutgoingJoinRequestRow)
            .toList();
    }

    @Transactional
    public GroupDtos.OutgoingGroupJoinRequestRow cancelJoinRequest(Long groupId) {
        User currentUser = currentUser();
        GroupJoinRequest joinRequest = groupJoinRequestRepository.findByGroupIdAndApplicantIdAndStatus(
                groupId,
                currentUser.getId(),
                GroupJoinRequestStatus.PENDING)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Pending join request not found"));
        joinRequest.setStatus(GroupJoinRequestStatus.CANCELED);
        joinRequest.setReviewedBy(null);
        joinRequest.setReviewedAt(LocalDateTime.now());
        return toOutgoingJoinRequestRow(joinRequest);
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.GroupJoinRequestRow> listIncomingJoinRequests() {
        User currentUser = currentUser();
        List<Long> manageableGroupIds = manageableGroupIds(currentUser.getId());
        if (manageableGroupIds.isEmpty()) {
            return List.of();
        }
        return groupJoinRequestRepository.findByGroupIdInAndStatusOrderByCreatedAtDesc(manageableGroupIds, GroupJoinRequestStatus.PENDING).stream()
            .map(this::toJoinRequestRow)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.GroupJoinRequestRow> listJoinRequests(Long groupId) {
        requireManagerMember(groupId, currentUser().getId());
        return groupJoinRequestRepository.findByGroupIdAndStatusOrderByCreatedAtDesc(groupId, GroupJoinRequestStatus.PENDING).stream()
            .map(this::toJoinRequestRow)
            .toList();
    }

    @Transactional
    public GroupDtos.GroupJoinRequestRow approveJoinRequest(Long requestId) {
        User currentUser = currentUser();
        GroupJoinRequest joinRequest = groupJoinRequestRepository.findById(requestId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Join request not found"));
        ChatGroup group = requireGroup(joinRequest.getGroup().getId());
        requireManagerMember(group.getId(), currentUser.getId());
        ensureGroupActive(group);
        ensurePending(joinRequest);
        if (groupMemberRepository.findByGroupIdAndUserId(group.getId(), joinRequest.getApplicant().getId()).isPresent()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Applicant is already a group member");
        }
        ensureActiveUser(joinRequest.getApplicant(), "Applicant is unavailable");

        addMember(group, joinRequest.getApplicant(), GroupRole.MEMBER);
        joinRequest.setStatus(GroupJoinRequestStatus.APPROVED);
        joinRequest.setReviewedBy(currentUser);
        joinRequest.setReviewedAt(LocalDateTime.now());
        conversationService.publishConversationUpdated(group.getConversation(), toResponse(group));
        publishGroupSystemMessage(
            group,
            currentUser,
            "group_join_approved",
            joinRequest.getApplicant().getNickname() + " 已加入群聊");
        return toJoinRequestRow(joinRequest);
    }

    @Transactional
    public GroupDtos.GroupJoinRequestRow rejectJoinRequest(Long requestId) {
        User currentUser = currentUser();
        GroupJoinRequest joinRequest = groupJoinRequestRepository.findById(requestId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Join request not found"));
        ChatGroup group = requireGroup(joinRequest.getGroup().getId());
        requireManagerMember(group.getId(), currentUser.getId());
        ensureGroupActive(group);
        ensurePending(joinRequest);
        joinRequest.setStatus(GroupJoinRequestStatus.REJECTED);
        joinRequest.setReviewedBy(currentUser);
        joinRequest.setReviewedAt(LocalDateTime.now());
        return toJoinRequestRow(joinRequest);
    }

    @Transactional
    public GroupDtos.GroupResponse inviteMember(Long groupId, GroupDtos.InviteMemberRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireManagerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        User invitedUser = userService.requireUser(request.userId());
        ensureActiveUser(invitedUser, "Cannot invite disabled user");
        addMember(group, invitedUser, GroupRole.MEMBER);
        GroupDtos.GroupResponse response = toResponse(group);
        conversationService.publishConversationUpdated(group.getConversation(), response);
        return response;
    }

    @Transactional
    public GroupDtos.GroupResponse updateNotice(Long groupId, GroupDtos.UpdateNoticeRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireManagerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        group.setNotice(request.notice().trim());
        GroupDtos.GroupResponse response = toResponse(group);
        conversationService.publishConversationUpdated(group.getConversation(), response);
        return response;
    }

    @Transactional
    public GroupDtos.GroupResponse updateAvatar(Long groupId, GroupDtos.UpdateAvatarRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireManagerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        group.setGroupAvatar(normalizeNullable(request.groupAvatar()));
        group.getConversation().setAvatarUrl(normalizeNullable(request.groupAvatar()));
        GroupDtos.GroupResponse response = toResponse(group);
        conversationService.publishConversationUpdated(group.getConversation(), response);
        return response;
    }

    @Transactional
    public List<GroupDtos.GroupMemberRow> updateGroupNickname(Long groupId, GroupDtos.UpdateGroupNicknameRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        ensureGroupActive(group);
        GroupMember currentMember = requireGroupMember(groupId, currentUser.getId());
        GroupMember targetMember = requireGroupMember(groupId, request.userId());
        boolean editingSelf = currentUser.getId().equals(request.userId());
        if (!editingSelf) {
            ensureCanEditNickname(currentMember, targetMember);
        }
        targetMember.setGroupNickname(request.groupNickname().trim());
        conversationService.publishConversationUpdated(group.getConversation(), null);
        return listMembers(groupId);
    }

    @Transactional
    public GroupDtos.GroupResponse muteMember(Long groupId, GroupDtos.MuteMemberRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        GroupMember actor = requireManagerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        GroupMember target = requireGroupMember(groupId, request.userId());
        ensureCanManageTarget(actor, target, "Cannot mute this member");
        target.setMuteEndTime(LocalDateTime.now().plusMinutes(request.muteMinutes()));
        GroupDtos.GroupResponse response = toResponse(group);
        conversationService.publishConversationUpdated(group.getConversation(), response);
        return response;
    }

    @Transactional
    public GroupDtos.GroupResponse kickMember(Long groupId, GroupDtos.KickMemberRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        GroupMember actor = requireManagerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        GroupMember target = requireGroupMember(groupId, request.userId());
        ensureCanManageTarget(actor, target, "Cannot kick this member");
        groupMemberRepository.delete(target);
        conversationService.removeMember(group.getConversation(), target.getUser());
        GroupDtos.GroupResponse response = toResponse(group);
        conversationService.publishConversationUpdated(group.getConversation(), response);
        return response;
    }

    @Transactional
    public List<GroupDtos.GroupMemberRow> updateMemberRole(Long groupId, Long userId, GroupDtos.UpdateMemberRoleRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireOwnerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        GroupMember target = requireGroupMember(groupId, userId);
        if (target.getRole() == GroupRole.OWNER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cannot change owner role with this endpoint");
        }
        GroupRole targetRole;
        try {
            targetRole = GroupRole.valueOf(request.role().trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Unsupported group role");
        }
        if (targetRole == GroupRole.OWNER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Use transfer owner to assign owner role");
        }
        if (targetRole == GroupRole.ADMIN) {
            ensureActiveUser(target.getUser(), "Disabled user cannot become admin");
        }
        target.setRole(targetRole);
        conversationService.publishConversationUpdated(group.getConversation(), null);
        publishGroupSystemMessage(
            group,
            currentUser,
            "group_role_changed",
            target.getUser().getNickname() + (targetRole == GroupRole.ADMIN ? " 已被设为管理员" : " 已被取消管理员身份"));
        return listMembers(groupId);
    }

    @Transactional
    public GroupDtos.GroupResponse transferOwner(Long groupId, GroupDtos.TransferOwnerRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        GroupMember ownerMember = requireOwnerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        if (currentUser.getId().equals(request.targetUserId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Target owner cannot be the current owner");
        }
        GroupMember targetMember = requireGroupMember(groupId, request.targetUserId());
        ensureActiveUser(targetMember.getUser(), "Disabled user cannot become group owner");
        targetMember.setRole(GroupRole.OWNER);
        ownerMember.setRole(GroupRole.MEMBER);
        group.setOwner(targetMember.getUser());
        GroupDtos.GroupResponse response = toResponse(group);
        conversationService.publishConversationUpdated(group.getConversation(), response);
        publishGroupSystemMessage(
            group,
            currentUser,
            "group_owner_transferred",
            "群主已转让给 " + targetMember.getUser().getNickname());
        return response;
    }

    @Transactional
    public GroupDtos.GroupResponse disbandGroup(Long groupId) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireOwnerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        LocalDateTime now = LocalDateTime.now();
        group.setStatus(GroupStatus.DISBANDED);
        group.setDisbandedAt(now);
        closePendingJoinRequests(group, currentUser, now);
        GroupDtos.GroupResponse response = toResponse(group);
        conversationService.publishConversationUpdated(group.getConversation(), response);
        publishGroupSystemMessage(group, currentUser, "group_disbanded", "群聊已被解散，当前仅支持查看历史消息。");
        return response;
    }

    @Transactional
    public void leaveGroup(Long groupId) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        ensureGroupActive(group);
        GroupMember member = requireGroupMember(groupId, currentUser.getId());
        if (member.getRole() == GroupRole.OWNER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Group owner cannot leave the group");
        }
        groupMemberRepository.delete(member);
        conversationService.removeMember(group.getConversation(), currentUser);
        conversationService.publishConversationUpdated(group.getConversation(), toResponse(group));
    }

    public ChatGroup requireGroup(Long groupId) {
        return chatGroupRepository.findById(groupId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Group not found"));
    }

    public ChatGroup requireByConversationId(Long conversationId) {
        return chatGroupRepository.findByConversationId(conversationId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Group not found"));
    }

    public void ensureGroupActive(ChatGroup group) {
        if (group.getStatus() == GroupStatus.DISBANDED) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Group has been disbanded");
        }
    }

    @Transactional(readOnly = true)
    public GroupDtos.GroupResponse detail(Long groupId) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireGroupMember(groupId, currentUser.getId());
        return toResponse(group);
    }

    public GroupMember requireGroupMember(Long groupId, Long userId) {
        return groupMemberRepository.findByGroupIdAndUserId(groupId, userId)
            .orElseThrow(() -> new BusinessException(HttpStatus.FORBIDDEN, "You are not a group member"));
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.GroupMemberRow> listMembers(Long groupId) {
        User currentUser = currentUser();
        requireGroupMember(groupId, currentUser.getId());
        return groupMemberRepository.findByGroupId(groupId).stream()
            .map(member -> new GroupDtos.GroupMemberRow(
                member.getUser().getId(),
                member.getUser().getUsername(),
                member.getUser().getNickname(),
                member.getGroupNickname(),
                member.getUser().getAvatarUrl(),
                member.getRole().name(),
                member.getMuteEndTime()))
            .toList();
    }

    @Transactional(readOnly = true)
    public GroupDtos.GroupCheckInSummary todayCheckIns(Long groupId) {
        User currentUser = currentUser();
        requireGroupMember(groupId, currentUser.getId());
        return buildTodayCheckInSummary(requireGroup(groupId), currentUser.getId());
    }

    @Transactional
    public GroupDtos.GroupCheckInSummary checkIn(Long groupId) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireGroupMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        LocalDate today = LocalDate.now();
        if (groupCheckInRepository.existsByGroupIdAndUserIdAndCheckInDate(groupId, currentUser.getId(), today)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Already checked in today");
        }

        GroupCheckIn latest = groupCheckInRepository.findTopByGroupIdAndUserIdOrderByCheckInDateDesc(groupId, currentUser.getId()).orElse(null);
        int streakDays = 1;
        if (latest != null && latest.getCheckInDate() != null) {
            if (latest.getCheckInDate().plusDays(1).isEqual(today)) {
                streakDays = latest.getStreakDays() + 1;
            } else if (latest.getCheckInDate().isEqual(today)) {
                streakDays = latest.getStreakDays();
            }
        }

        GroupCheckIn record = new GroupCheckIn();
        record.setGroup(group);
        record.setUser(currentUser);
        record.setCheckInDate(today);
        record.setCheckInTime(LocalDateTime.now());
        record.setStreakDays(streakDays);
        groupCheckInRepository.save(record);
        return buildTodayCheckInSummary(group, currentUser.getId());
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.GroupPollRow> listPolls(Long groupId) {
        User currentUser = currentUser();
        requireGroupMember(groupId, currentUser.getId());
        return groupPollRepository.findByGroupIdOrderByCreatedAtDesc(groupId).stream()
            .map(poll -> toPollRow(poll, currentUser.getId()))
            .toList();
    }

    @Transactional
    public GroupDtos.GroupPollRow createPoll(Long groupId, GroupDtos.CreatePollRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireGroupMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        List<String> normalizedOptions = request.options() == null ? List.of() : request.options().stream()
            .map(option -> option == null ? "" : option.trim())
            .filter(option -> !option.isBlank())
            .distinct()
            .toList();
        if (normalizedOptions.size() < 2) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "At least two options are required");
        }

        GroupPoll poll = new GroupPoll();
        poll.setGroup(group);
        poll.setCreator(currentUser);
        poll.setQuestion(request.question().trim());
        poll.setMultipleChoice(request.multipleChoice());
        GroupPoll saved = groupPollRepository.save(poll);

        for (int index = 0; index < normalizedOptions.size(); index += 1) {
            GroupPollOption option = new GroupPollOption();
            option.setPoll(saved);
            option.setOptionText(normalizedOptions.get(index));
            option.setSortOrder(index);
            groupPollOptionRepository.save(option);
        }

        conversationService.publishConversationUpdated(group.getConversation(), null);
        return toPollRow(saved, currentUser.getId());
    }

    @Transactional
    public GroupDtos.GroupPollRow vote(Long groupId, Long pollId, GroupDtos.VotePollRequest request) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireGroupMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        GroupPoll poll = groupPollRepository.findById(pollId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Poll not found"));
        if (!poll.getGroup().getId().equals(groupId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Poll does not belong to this group");
        }
        if (poll.isClosed()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Poll is closed");
        }
        List<Long> optionIds = request.optionIds() == null ? List.of() : request.optionIds().stream().distinct().toList();
        if (optionIds.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "At least one option must be selected");
        }
        if (!poll.isMultipleChoice() && optionIds.size() > 1) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "This poll only allows one option");
        }

        List<GroupPollOption> options = groupPollOptionRepository.findByPollIdOrderBySortOrderAscIdAsc(pollId);
        Set<Long> validOptionIds = options.stream().map(GroupPollOption::getId).collect(Collectors.toSet());
        if (!validOptionIds.containsAll(optionIds)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Selected options are invalid");
        }

        groupPollVoteRepository.deleteByPollIdAndUserId(pollId, currentUser.getId());
        for (Long optionId : optionIds) {
            GroupPollOption option = options.stream()
                .filter(candidate -> candidate.getId().equals(optionId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Selected options are invalid"));
            GroupPollVote vote = new GroupPollVote();
            vote.setPoll(poll);
            vote.setOption(option);
            vote.setUser(currentUser);
            vote.setVotedAt(LocalDateTime.now());
            groupPollVoteRepository.save(vote);
        }

        conversationService.publishConversationUpdated(group.getConversation(), null);
        return toPollRow(poll, currentUser.getId());
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.GroupEssenceRow> listEssences(Long groupId) {
        User currentUser = currentUser();
        requireGroupMember(groupId, currentUser.getId());
        return groupMessageRepository.findByGroupIdAndEssenceFlagTrueOrderByEssenceSetAtDescIdDesc(groupId).stream()
            .filter(message -> !message.isRecallFlag())
            .filter(message -> !parseDeletedByUsers(message.getDeletedByUserIds()).contains(currentUser.getId()))
            .map(this::toEssenceRow)
            .toList();
    }

    @Transactional
    public GroupDtos.GroupEssenceRow markEssence(Long groupId, Long messageId) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireManagerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        GroupMessage message = requireGroupMessage(groupId, messageId);
        if (message.isRecallFlag()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Recalled messages cannot be marked as essence");
        }
        if (parseDeletedByUsers(message.getDeletedByUserIds()).contains(currentUser.getId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Only visible group messages can be marked as essence");
        }
        message.setEssenceFlag(true);
        message.setEssenceSetAt(LocalDateTime.now());
        message.setEssenceSetByUserId(currentUser.getId());
        conversationService.publishConversationUpdated(group.getConversation(), null);
        return toEssenceRow(message);
    }

    @Transactional
    public void clearEssence(Long groupId, Long messageId) {
        User currentUser = currentUser();
        ChatGroup group = requireGroup(groupId);
        requireManagerMember(groupId, currentUser.getId());
        ensureGroupActive(group);
        GroupMessage message = requireGroupMessage(groupId, messageId);
        message.setEssenceFlag(false);
        message.setEssenceSetAt(null);
        message.setEssenceSetByUserId(null);
        conversationService.publishConversationUpdated(group.getConversation(), null);
    }

    private void ensureCanEditNickname(GroupMember actor, GroupMember target) {
        if (actor.getRole() == GroupRole.OWNER) {
            return;
        }
        if (actor.getRole() == GroupRole.ADMIN && target.getRole() == GroupRole.MEMBER) {
            return;
        }
        throw new BusinessException(HttpStatus.FORBIDDEN, "Only authorized group managers can edit this member");
    }

    private void ensureCanManageTarget(GroupMember actor, GroupMember target, String message) {
        if (target.getRole() == GroupRole.OWNER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cannot manage group owner");
        }
        if (actor.getUser().getId().equals(target.getUser().getId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cannot manage yourself");
        }
        if (actor.getRole() == GroupRole.OWNER) {
            return;
        }
        if (actor.getRole() == GroupRole.ADMIN && target.getRole() == GroupRole.MEMBER) {
            return;
        }
        throw new BusinessException(HttpStatus.FORBIDDEN, message);
    }

    private void ensurePending(GroupJoinRequest joinRequest) {
        if (joinRequest.getStatus() != GroupJoinRequestStatus.PENDING) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Join request has already been processed");
        }
    }

    private void ensureActiveUser(User user, String message) {
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private GroupMember requireManagerMember(Long groupId, Long userId) {
        GroupMember member = requireGroupMember(groupId, userId);
        if (member.getRole() == GroupRole.MEMBER) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Group admin access required");
        }
        return member;
    }

    private GroupMember requireOwnerMember(Long groupId, Long userId) {
        GroupMember member = requireGroupMember(groupId, userId);
        if (member.getRole() != GroupRole.OWNER) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Group owner access required");
        }
        return member;
    }

    private boolean addMember(ChatGroup group, User user, GroupRole role) {
        if (groupMemberRepository.findByGroupIdAndUser(group.getId(), user).isPresent()) {
            return false;
        }
        GroupMember member = new GroupMember();
        member.setGroup(group);
        member.setUser(user);
        member.setRole(role);
        groupMemberRepository.save(member);
        conversationService.ensureMember(group.getConversation(), user);
        return true;
    }

    private void closePendingJoinRequests(ChatGroup group, User reviewer, LocalDateTime reviewedAt) {
        groupJoinRequestRepository.findByGroupIdAndStatusOrderByCreatedAtDesc(group.getId(), GroupJoinRequestStatus.PENDING)
            .forEach(joinRequest -> {
                joinRequest.setStatus(GroupJoinRequestStatus.CANCELED);
                joinRequest.setReviewedBy(reviewer);
                joinRequest.setReviewedAt(reviewedAt);
            });
    }

    private GroupJoinRelationStatus resolveGroupRelationStatus(ChatGroup group, User currentUser) {
        if (groupMemberRepository.findByGroupIdAndUserId(group.getId(), currentUser.getId()).isPresent()) {
            return GroupJoinRelationStatus.JOINED;
        }
        if (groupJoinRequestRepository.existsByGroupIdAndApplicantIdAndStatus(group.getId(), currentUser.getId(), GroupJoinRequestStatus.PENDING)) {
            return GroupJoinRelationStatus.PENDING;
        }
        return GroupJoinRelationStatus.NONE;
    }

    private List<Long> manageableGroupIds(Long userId) {
        return groupMemberRepository.findByUserId(userId).stream()
            .filter(member -> member.getRole() != GroupRole.MEMBER)
            .map(member -> member.getGroup().getId())
            .toList();
    }

    private GroupDtos.GroupResponse toResponse(ChatGroup group) {
        return new GroupDtos.GroupResponse(
            group.getId(),
            group.getConversation().getId(),
            group.getGroupName(),
            group.getGroupAvatar(),
            group.getNotice(),
            group.getOwner().getId(),
            group.getStatus(),
            group.getDisbandedAt());
    }

    private GroupDtos.GroupJoinRequestRow toJoinRequestRow(GroupJoinRequest joinRequest) {
        User reviewer = joinRequest.getReviewedBy();
        return new GroupDtos.GroupJoinRequestRow(
            joinRequest.getId(),
            joinRequest.getGroup().getId(),
            joinRequest.getGroup().getGroupName(),
            joinRequest.getApplicant().getId(),
            joinRequest.getApplicant().getUsername(),
            joinRequest.getApplicant().getNickname(),
            joinRequest.getApplicant().getAvatarUrl(),
            joinRequest.getVerifyMessage(),
            joinRequest.getStatus(),
            joinRequest.getCreatedAt(),
            joinRequest.getReviewedAt(),
            reviewer == null ? null : reviewer.getId(),
            reviewer == null ? null : reviewer.getNickname()
        );
    }

    private GroupDtos.OutgoingGroupJoinRequestRow toOutgoingJoinRequestRow(GroupJoinRequest joinRequest) {
        User reviewer = joinRequest.getReviewedBy();
        ChatGroup group = joinRequest.getGroup();
        return new GroupDtos.OutgoingGroupJoinRequestRow(
            joinRequest.getId(),
            group.getId(),
            group.getConversation().getId(),
            group.getGroupName(),
            group.getGroupAvatar(),
            group.getOwner().getNickname(),
            joinRequest.getVerifyMessage(),
            joinRequest.getStatus(),
            joinRequest.getCreatedAt(),
            joinRequest.getReviewedAt(),
            reviewer == null ? null : reviewer.getId(),
            reviewer == null ? null : reviewer.getNickname()
        );
    }

    private GroupDtos.GroupCheckInSummary buildTodayCheckInSummary(ChatGroup group, Long currentUserId) {
        LocalDate today = LocalDate.now();
        List<GroupDtos.GroupCheckInRow> rows = groupCheckInRepository.findByGroupIdAndCheckInDateOrderByCheckInTimeAsc(group.getId(), today).stream()
            .map(record -> {
                GroupMember member = groupMemberRepository.findByGroupIdAndUserId(group.getId(), record.getUser().getId()).orElse(null);
                String groupNickname = member == null ? null : member.getGroupNickname();
                return new GroupDtos.GroupCheckInRow(
                    record.getUser().getId(),
                    record.getUser().getUsername(),
                    record.getUser().getNickname(),
                    groupNickname,
                    record.getUser().getAvatarUrl(),
                    record.getCheckInTime(),
                    record.getStreakDays());
            })
            .toList();
        GroupCheckIn latest = groupCheckInRepository.findTopByGroupIdAndUserIdOrderByCheckInDateDesc(group.getId(), currentUserId).orElse(null);
        boolean checkedInToday = latest != null && today.isEqual(latest.getCheckInDate());
        int streakDays = checkedInToday && latest != null ? latest.getStreakDays() : 0;
        return new GroupDtos.GroupCheckInSummary(
            group.getId(),
            today,
            checkedInToday,
            streakDays,
            rows.size(),
            rows);
    }

    private GroupDtos.GroupPollRow toPollRow(GroupPoll poll, Long currentUserId) {
        List<GroupPollOption> options = groupPollOptionRepository.findByPollIdOrderBySortOrderAscIdAsc(poll.getId());
        List<GroupPollVote> votes = groupPollVoteRepository.findByPollId(poll.getId());
        List<Long> myOptionIds = votes.stream()
            .filter(vote -> vote.getUser().getId().equals(currentUserId))
            .map(vote -> vote.getOption().getId())
            .distinct()
            .toList();
        List<GroupDtos.GroupPollOptionRow> optionRows = options.stream()
            .map(option -> new GroupDtos.GroupPollOptionRow(
                option.getId(),
                option.getOptionText(),
                (int) votes.stream().filter(vote -> vote.getOption().getId().equals(option.getId())).count()))
            .toList();
        return new GroupDtos.GroupPollRow(
            poll.getId(),
            poll.getQuestion(),
            poll.isMultipleChoice(),
            poll.isClosed(),
            poll.getCreatedAt(),
            poll.getCreator().getNickname(),
            votes.size(),
            !myOptionIds.isEmpty(),
            myOptionIds,
            optionRows);
    }

    private GroupMessage requireGroupMessage(Long groupId, Long messageId) {
        GroupMessage message = groupMessageRepository.findById(messageId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Group message not found"));
        if (!message.getGroup().getId().equals(groupId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Message does not belong to this group");
        }
        return message;
    }

    private GroupDtos.GroupEssenceRow toEssenceRow(GroupMessage message) {
        User setter = userService.requireUser(message.getEssenceSetByUserId());
        String senderDisplayName = message.getSenderGroupNickname() == null || message.getSenderGroupNickname().isBlank()
            ? message.getFromUser().getNickname()
            : message.getSenderGroupNickname().trim();
        return new GroupDtos.GroupEssenceRow(
            message.getId(),
            message.getConversation().getId(),
            message.getContentType().name(),
            message.getContent(),
            new MessageDtos.SenderView(
                message.getFromUser().getId(),
                message.getFromUser().getUsername(),
                senderDisplayName,
                message.getFromUser().getAvatarUrl()),
            message.getSendTime(),
            new GroupDtos.EssenceOperator(setter.getId(), setter.getNickname()),
            message.getEssenceSetAt()
        );
    }

    private Set<Long> parseDeletedByUsers(String raw) {
        if (raw == null || raw.isBlank()) {
            return new LinkedHashSet<>();
        }
        Set<Long> deletedBy = new LinkedHashSet<>();
        Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .map(Long::valueOf)
            .forEach(deletedBy::add);
        return deletedBy;
    }

    private void publishGroupSystemMessage(ChatGroup group, User sender, String kind, String summaryText) {
        applicationEventPublisher.publishEvent(new GroupSystemMessageRequestedEvent(
            group,
            sender,
            new MessageDtos.SystemMeta(kind, null, null, null, summaryText)
        ));
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private User currentUser() {
        return userService.requireUser(SecurityUtils.currentUser().getId());
    }
}
