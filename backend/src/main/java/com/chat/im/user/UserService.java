package com.chat.im.user;

import com.chat.im.chatgroup.GroupMemberRepository;
import com.chat.im.common.enums.FriendRelationStatus;
import com.chat.im.common.enums.FriendRequestStatus;
import com.chat.im.common.enums.UserStatus;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.friend.FriendRequestRepository;
import com.chat.im.friend.FriendshipRepository;
import com.chat.im.security.SecurityUtils;
import jakarta.transaction.Transactional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final FriendshipRepository friendshipRepository;
    private final FriendRequestRepository friendRequestRepository;
    private final GroupMemberRepository groupMemberRepository;

    public User requireUser(Long userId) {
        return userRepository.findById(userId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "User not found"));
    }

    public User requireByUsername(String username) {
        return userRepository.findByUsername(username)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "User not found"));
    }

    @Transactional
    public java.util.List<UserDtos.UserSearchRow> searchUsers(String keyword, Integer limit) {
        User currentUser = requireUser(SecurityUtils.currentUser().getId());
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        if (normalizedKeyword.isEmpty()) {
            return java.util.List.of();
        }
        int resolvedLimit = limit == null || limit <= 0 ? 20 : Math.min(limit, 50);
        Set<Long> currentUserGroupIds = groupMemberRepository.findByUserId(currentUser.getId()).stream()
            .map(member -> member.getGroup().getId())
            .collect(Collectors.toSet());
        return userRepository.searchUsers(
                currentUser.getId(),
                UserStatus.DISABLED,
                normalizedKeyword,
                PageRequest.of(0, resolvedLimit))
            .stream()
            .map(candidate -> new UserDtos.UserSearchRow(
                candidate.getId(),
                candidate.getUsername(),
                candidate.getNickname(),
                candidate.getAvatarUrl(),
                candidate.getSignature(),
                countCommonGroups(candidate.getId(), currentUserGroupIds),
                resolveRelationStatus(currentUser, candidate)))
            .toList();
    }

    public UserDtos.UserProfileResponse currentProfile() {
        User user = requireUser(SecurityUtils.currentUser().getId());
        return toProfile(user);
    }

    @Transactional
    public UserDtos.UserProfileResponse updateProfile(UserDtos.UpdateProfileRequest request) {
        User user = requireUser(SecurityUtils.currentUser().getId());
        return updateProfile(user, request);
    }

    @Transactional
    public UserDtos.UserProfileResponse updateProfile(User user, UserDtos.UpdateProfileRequest request) {
        if (request.nickname() != null && !request.nickname().isBlank()) {
            user.setNickname(request.nickname().trim());
        }
        if (request.avatarUrl() != null) {
            user.setAvatarUrl(request.avatarUrl().trim());
        }
        if (request.signature() != null) {
            user.setSignature(blankToNull(request.signature()));
        }
        if (request.qzoneUrl() != null) {
            user.setQzoneUrl(blankToNull(request.qzoneUrl()));
        }
        if (request.status() != null && request.status() != com.chat.im.common.enums.UserStatus.DISABLED) {
            user.setStatus(request.status());
        }
        if (request.momentVisibilityWindow() != null) {
            user.setMomentVisibilityWindow(request.momentVisibilityWindow());
        }
        return toProfile(user);
    }

    public UserDtos.UserProfileResponse toProfile(User user) {
        return new UserDtos.UserProfileResponse(
            user.getId(),
            user.getUsername(),
            user.getNickname(),
            user.getEmail(),
            user.getPhone(),
            user.getAvatarUrl(),
            user.getSignature(),
            user.getQzoneUrl(),
            user.getLoginCount(),
            user.getStatus(),
            user.getRole(),
            user.getMomentVisibilityWindow());
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private FriendRelationStatus resolveRelationStatus(User currentUser, User candidate) {
        if (friendshipRepository.findByOwnerAndFriend(currentUser, candidate).isPresent()) {
            return FriendRelationStatus.FRIEND;
        }
        if (friendRequestRepository.existsByFromUserAndToUserAndStatus(currentUser, candidate, FriendRequestStatus.PENDING)) {
            return FriendRelationStatus.OUTGOING_PENDING;
        }
        if (friendRequestRepository.existsByFromUserAndToUserAndStatus(candidate, currentUser, FriendRequestStatus.PENDING)) {
            return FriendRelationStatus.INCOMING_PENDING;
        }
        return FriendRelationStatus.NONE;
    }

    private long countCommonGroups(Long candidateUserId, Set<Long> currentUserGroupIds) {
        if (currentUserGroupIds.isEmpty()) {
            return 0L;
        }
        return groupMemberRepository.findByUserId(candidateUserId).stream()
            .map(member -> member.getGroup().getId())
            .filter(currentUserGroupIds::contains)
            .distinct()
            .count();
    }
}
