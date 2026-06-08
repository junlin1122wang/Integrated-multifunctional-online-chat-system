package com.chat.im.friend;

import com.chat.im.chatgroup.GroupMemberRepository;
import com.chat.im.common.enums.FriendRequestStatus;
import com.chat.im.common.enums.UserStatus;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.conversation.ConversationService;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import com.chat.im.user.UserService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FriendService {

    private final FriendRequestRepository friendRequestRepository;
    private final FriendshipRepository friendshipRepository;
    private final FriendGroupRepository friendGroupRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final ConversationService conversationService;
    private final GroupMemberRepository groupMemberRepository;

    @Transactional
    public void sendFriendRequest(FriendDtos.SendFriendRequestRequest request) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        User target = userRepository.findByUsername(request.targetUsername())
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Target user not found"));
        if (currentUser.getId().equals(target.getId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cannot add yourself");
        }
        if (target.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Target user is unavailable");
        }
        if (friendshipRepository.findByOwnerAndFriend(currentUser, target).isPresent()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Already friends");
        }
        if (friendRequestRepository.existsByFromUserAndToUserAndStatus(currentUser, target, FriendRequestStatus.PENDING)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Pending request already exists");
        }
        FriendRequest friendRequest = new FriendRequest();
        friendRequest.setFromUser(currentUser);
        friendRequest.setToUser(target);
        friendRequest.setVerifyMessage(request.verifyMessage());
        friendRequestRepository.save(friendRequest);
    }

    @Transactional(readOnly = true)
    public List<FriendDtos.FriendRequestResponse> currentUserRequests() {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        return friendRequestRepository.findByToUserOrderByCreatedAtDesc(currentUser).stream()
            .map(request -> new FriendDtos.FriendRequestResponse(
                request.getId(),
                request.getFromUser().getUsername(),
                request.getFromUser().getNickname(),
                request.getVerifyMessage(),
                request.getStatus()))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<FriendDtos.SentFriendRequestResponse> currentUserOutgoingRequests() {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        return friendRequestRepository.findByFromUserOrderByCreatedAtDesc(currentUser).stream()
            .map(request -> new FriendDtos.SentFriendRequestResponse(
                request.getId(),
                request.getToUser().getId(),
                request.getToUser().getUsername(),
                request.getToUser().getNickname(),
                request.getToUser().getAvatarUrl(),
                request.getVerifyMessage(),
                request.getStatus(),
                request.getCreatedAt()))
            .toList();
    }

    @Transactional
    public void acceptRequest(Long requestId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        FriendRequest request = friendRequestRepository.findById(requestId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Friend request not found"));
        if (!request.getToUser().getId().equals(currentUser.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cannot accept this request");
        }
        request.setStatus(FriendRequestStatus.ACCEPTED);

        if (friendshipRepository.findByOwnerAndFriend(currentUser, request.getFromUser()).isEmpty()) {
            Friendship left = new Friendship();
            left.setOwner(request.getFromUser());
            left.setFriend(currentUser);
            left.setFriendGroup(defaultGroup(request.getFromUser()));
            friendshipRepository.save(left);

            Friendship right = new Friendship();
            right.setOwner(currentUser);
            right.setFriend(request.getFromUser());
            right.setFriendGroup(defaultGroup(currentUser));
            friendshipRepository.save(right);
        }

        conversationService.createPrivateConversation(request.getFromUser(), currentUser);
    }

    @Transactional
    public void rejectRequest(Long requestId) {
        updateRequestStatus(requestId, FriendRequestStatus.REJECTED);
    }

    @Transactional
    public void ignoreRequest(Long requestId) {
        updateRequestStatus(requestId, FriendRequestStatus.IGNORED);
    }

    @Transactional
    public FriendDtos.FriendResponse moveFriendToGroup(Long friendshipId, FriendDtos.MoveFriendGroupRequest request) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Friendship friendship = requireOwnedFriendship(friendshipId, currentUser);
        FriendGroup friendGroup = friendGroupRepository.findByIdAndUser(request.groupId(), currentUser)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Friend group not found"));
        friendship.setFriendGroup(friendGroup);
        return toFriendResponse(friendship);
    }

    @Transactional
    public FriendDtos.FriendResponse blockFriend(Long friendshipId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Friendship friendship = requireOwnedFriendship(friendshipId, currentUser);
        friendship.setBlocked(true);
        return toFriendResponse(friendship);
    }

    @Transactional
    public FriendDtos.FriendResponse unblockFriend(Long friendshipId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Friendship friendship = requireOwnedFriendship(friendshipId, currentUser);
        friendship.setBlocked(false);
        return toFriendResponse(friendship);
    }

    @Transactional
    public void deleteFriend(Long friendshipId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Friendship friendship = requireOwnedFriendship(friendshipId, currentUser);
        User target = friendship.getFriend();

        friendshipRepository.delete(friendship);
        friendshipRepository.findByOwnerAndFriend(target, currentUser)
            .ifPresent(friendshipRepository::delete);

        conversationService.deletePrivateConversation(currentUser, target);
    }

    @Transactional(readOnly = true)
    public List<FriendDtos.FriendGroupResponse> currentUserGroups() {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        return friendGroupRepository.findByUserOrderBySortOrderAscIdAsc(currentUser)
            .stream()
            .map(group -> new FriendDtos.FriendGroupResponse(group.getId(), group.getGroupName(), group.getSortOrder()))
            .toList();
    }

    @Transactional
    public FriendDtos.FriendGroupResponse createFriendGroup(FriendDtos.CreateFriendGroupRequest request) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        String normalizedName = request.groupName().trim();
        if (friendGroupRepository.existsByUserAndGroupName(currentUser, normalizedName)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Friend group already exists");
        }

        FriendGroup friendGroup = new FriendGroup();
        friendGroup.setUser(currentUser);
        friendGroup.setGroupName(normalizedName);
        friendGroup.setSortOrder(resolveSortOrder(currentUser, request.sortOrder()));
        FriendGroup saved = friendGroupRepository.save(friendGroup);
        return new FriendDtos.FriendGroupResponse(saved.getId(), saved.getGroupName(), saved.getSortOrder());
    }

    @Transactional
    public FriendDtos.FriendGroupResponse renameFriendGroup(Long groupId, FriendDtos.RenameFriendGroupRequest request) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        FriendGroup friendGroup = requireOwnedGroup(groupId, currentUser);
        String normalizedName = request.groupName().trim();
        if (!friendGroup.getGroupName().equals(normalizedName)
            && friendGroupRepository.existsByUserAndGroupName(currentUser, normalizedName)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Friend group already exists");
        }
        friendGroup.setGroupName(normalizedName);
        return new FriendDtos.FriendGroupResponse(friendGroup.getId(), friendGroup.getGroupName(), friendGroup.getSortOrder());
    }

    @Transactional
    public void deleteFriendGroup(Long groupId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        FriendGroup friendGroup = requireOwnedGroup(groupId, currentUser);
        FriendGroup defaultGroup = defaultGroup(currentUser);
        if (defaultGroup.getId().equals(friendGroup.getId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Default friend group cannot be deleted");
        }
        friendshipRepository.findByOwner(currentUser).stream()
            .filter(friendship -> friendship.getFriendGroup() != null
                && friendship.getFriendGroup().getId().equals(friendGroup.getId()))
            .forEach(friendship -> friendship.setFriendGroup(defaultGroup));
        friendGroupRepository.delete(friendGroup);
    }

    @Transactional
    public FriendDtos.FriendResponse updateFriendRemark(Long friendshipId, FriendDtos.UpdateFriendRemarkRequest request) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Friendship friendship = requireOwnedFriendship(friendshipId, currentUser);
        friendship.setRemark(request.remark() == null || request.remark().isBlank() ? null : request.remark().trim());
        return toFriendResponse(friendship);
    }

    @Transactional
    public FriendDtos.FriendResponse updateSpecialCare(Long friendshipId, FriendDtos.UpdateSpecialCareRequest request) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        Friendship friendship = requireOwnedFriendship(friendshipId, currentUser);
        friendship.setSpecialCare(request.enabled());
        friendship.setSpecialCareSetAt(request.enabled() ? LocalDateTime.now() : null);
        return toFriendResponse(friendship);
    }

    @Transactional(readOnly = true)
    public List<FriendDtos.FriendResponse> currentUserFriends() {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        return friendshipRepository.findByOwner(currentUser).stream()
            .map(this::toFriendResponse)
            .toList();
    }

    private void updateRequestStatus(Long requestId, FriendRequestStatus status) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        FriendRequest request = friendRequestRepository.findById(requestId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Friend request not found"));
        if (!request.getToUser().getId().equals(currentUser.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cannot process this request");
        }
        if (request.getStatus() != FriendRequestStatus.PENDING) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Friend request already processed");
        }
        request.setStatus(status);
    }

    private Friendship requireOwnedFriendship(Long friendshipId, User currentUser) {
        return friendshipRepository.findByIdAndOwner(friendshipId, currentUser)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Friendship not found"));
    }

    private FriendGroup requireOwnedGroup(Long groupId, User currentUser) {
        return friendGroupRepository.findByIdAndUser(groupId, currentUser)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Friend group not found"));
    }

    private FriendDtos.FriendResponse toFriendResponse(Friendship friendship) {
        User owner = friendship.getOwner();
        User friend = friendship.getFriend();
        Set<Long> ownerGroupIds = groupMemberRepository.findByUserId(owner.getId()).stream()
            .map(member -> member.getGroup().getId())
            .collect(Collectors.toSet());
        long commonGroupCount = groupMemberRepository.findByUserId(friend.getId()).stream()
            .map(member -> member.getGroup().getId())
            .filter(ownerGroupIds::contains)
            .distinct()
            .count();
        return new FriendDtos.FriendResponse(
            friendship.getId(),
            friend.getId(),
            friend.getUsername(),
            friend.getNickname(),
            friend.getAvatarUrl(),
            friend.getSignature(),
            friend.getStatus(),
            friendship.getRemark(),
            friendship.isBlocked(),
            friendship.isSpecialCare(),
            friendship.getFriendGroup() == null ? null : friendship.getFriendGroup().getId(),
            friendship.getFriendGroup() == null ? null : friendship.getFriendGroup().getGroupName(),
            commonGroupCount,
            friend.getQzoneUrl());
    }

    private FriendGroup defaultGroup(User user) {
        return friendGroupRepository.findByUserOrderBySortOrderAscIdAsc(user).stream()
            .findFirst()
            .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Default friend group missing"));
    }

    private Integer resolveSortOrder(User user, Integer requestedSortOrder) {
        if (requestedSortOrder != null && requestedSortOrder > 0) {
            return requestedSortOrder;
        }
        return friendGroupRepository.findByUserOrderBySortOrderAscIdAsc(user).stream()
            .map(FriendGroup::getSortOrder)
            .filter(sortOrder -> sortOrder != null && sortOrder > 0)
            .max(Integer::compareTo)
            .orElse(0) + 1;
    }
}
