package com.chat.im.moment;

import com.chat.im.common.enums.MomentAudienceMode;
import com.chat.im.common.enums.MomentVisibilityWindow;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.friend.Friendship;
import com.chat.im.friend.FriendshipRepository;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MomentService {

    private final MomentPostRepository momentPostRepository;
    private final MomentPostImageRepository momentPostImageRepository;
    private final MomentCommentRepository momentCommentRepository;
    private final MomentLikeRepository momentLikeRepository;
    private final MomentDraftRepository momentDraftRepository;
    private final MomentInteractionReadStateRepository momentInteractionReadStateRepository;
    private final FriendshipRepository friendshipRepository;
    private final UserService userService;

    @Transactional(readOnly = true)
    public List<MomentDtos.MomentPostResponse> feed() {
        User currentUser = currentUser();
        List<User> visibleAuthors = new ArrayList<>();
        visibleAuthors.add(currentUser);
        visibleAuthors.addAll(visibleFriends(currentUser));
        List<MomentPost> posts = momentPostRepository.findByAuthorInAndDeletedFalseOrderByCreatedAtDesc(visibleAuthors).stream()
            .filter(post -> canViewPost(currentUser, post))
            .toList();
        return assemblePosts(posts, currentUser);
    }

    @Transactional
    public MomentDtos.MomentPostResponse create(MomentDtos.CreateMomentRequest request) {
        User currentUser = currentUser();
        MomentPost post = new MomentPost();
        post.setAuthor(currentUser);
        post.setContent(request.content().trim());
        post.setAudienceMode(request.audienceMode() == null ? MomentAudienceMode.ALL_FRIENDS : request.audienceMode());
        post.setAudienceUserIds(normalizeAudienceUserIds(currentUser, request.audienceUserIds()));
        MomentPost saved = momentPostRepository.save(post);

        List<String> imageUrls = normalizeImageUrls(request.imageUrls());
        for (int index = 0; index < imageUrls.size(); index += 1) {
            MomentPostImage image = new MomentPostImage();
            image.setPost(saved);
            image.setImageUrl(imageUrls.get(index));
            image.setSortOrder(index);
            momentPostImageRepository.save(image);
        }
        momentDraftRepository.deleteByAuthor(currentUser);
        return assemblePost(requireVisiblePost(saved.getId(), currentUser), currentUser);
    }

    @Transactional(readOnly = true)
    public List<MomentDtos.MomentPostResponse> userMoments(Long userId) {
        User currentUser = currentUser();
        User targetUser = userService.requireUser(userId);
        ensureCanViewAuthor(currentUser, targetUser);
        List<MomentPost> posts = momentPostRepository.findByAuthorAndDeletedFalseOrderByCreatedAtDesc(targetUser).stream()
            .filter(post -> canViewPost(currentUser, post))
            .sorted(Comparator
                .comparing(MomentPost::isPinned)
                .reversed()
                .thenComparing(MomentPost::getPinnedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(MomentPost::getCreatedAt, Comparator.reverseOrder()))
            .toList();
        return assemblePosts(posts, currentUser);
    }

    @Transactional(readOnly = true)
    public MomentDtos.MomentDraftResponse draft() {
        User currentUser = currentUser();
        return momentDraftRepository.findByAuthor(currentUser)
            .map(this::toDraftResponse)
            .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<MomentDtos.MomentInteractionResponse> interactions() {
        User currentUser = currentUser();
        LocalDateTime lastReadAt = momentInteractionReadStateRepository.findByUser(currentUser)
            .map(MomentInteractionReadState::getLastReadAt)
            .orElse(null);

        List<MomentDtos.MomentInteractionResponse> likes = momentLikeRepository
            .findByPostAuthorAndUserIdNotAndPostDeletedFalseOrderByCreatedAtDesc(currentUser, currentUser.getId())
            .stream()
            .map(like -> toInteractionResponse(like, lastReadAt))
            .toList();

        List<MomentDtos.MomentInteractionResponse> comments = momentCommentRepository
            .findByPostAuthorAndAuthorIdNotAndPostDeletedFalseOrderByCreatedAtDesc(currentUser, currentUser.getId())
            .stream()
            .map(comment -> toInteractionResponse(comment, lastReadAt))
            .toList();

        return java.util.stream.Stream.concat(likes.stream(), comments.stream())
            .sorted(Comparator.comparing(MomentDtos.MomentInteractionResponse::createdAt).reversed())
            .toList();
    }

    @Transactional
    public void markInteractionsRead() {
        User currentUser = currentUser();
        MomentInteractionReadState state = momentInteractionReadStateRepository.findByUser(currentUser)
            .orElseGet(() -> {
                MomentInteractionReadState created = new MomentInteractionReadState();
                created.setUser(currentUser);
                return created;
            });
        state.setLastReadAt(LocalDateTime.now());
        momentInteractionReadStateRepository.save(state);
    }

    @Transactional
    public MomentDtos.MomentDraftResponse saveDraft(MomentDtos.SaveMomentDraftRequest request) {
        User currentUser = currentUser();
        MomentDraft draft = momentDraftRepository.findByAuthor(currentUser).orElseGet(() -> {
            MomentDraft created = new MomentDraft();
            created.setAuthor(currentUser);
            return created;
        });
        draft.setContent(request.content() == null ? "" : request.content().trim());
        draft.setImageUrls(normalizeImageUrls(request.imageUrls()));
        draft.setAudienceMode(request.audienceMode() == null ? MomentAudienceMode.ALL_FRIENDS : request.audienceMode());
        draft.setAudienceUserIds(normalizeAudienceUserIds(currentUser, request.audienceUserIds()));
        return toDraftResponse(momentDraftRepository.save(draft));
    }

    @Transactional
    public void deleteDraft() {
        momentDraftRepository.deleteByAuthor(currentUser());
    }

    @Transactional
    public MomentDtos.MomentPostResponse pin(Long postId, boolean pinned) {
        User currentUser = currentUser();
        MomentPost post = momentPostRepository.findByIdAndDeletedFalse(postId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Moment not found"));
        if (!Objects.equals(post.getAuthor().getId(), currentUser.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cannot pin others' moments");
        }
        if (pinned) {
            momentPostRepository.findByAuthorAndPinnedTrueAndDeletedFalse(currentUser).stream()
                .filter(item -> !Objects.equals(item.getId(), post.getId()))
                .forEach(item -> {
                    item.setPinned(false);
                    item.setPinnedAt(null);
                });
            post.setPinned(true);
            post.setPinnedAt(LocalDateTime.now());
        } else {
            post.setPinned(false);
            post.setPinnedAt(null);
        }
        return assemblePost(post, currentUser);
    }

    @Transactional
    public MomentDtos.MomentPostResponse like(Long postId) {
        User currentUser = currentUser();
        MomentPost post = requireVisiblePost(postId, currentUser);
        momentLikeRepository.findByPostIdAndUser(postId, currentUser).orElseGet(() -> {
            MomentLike like = new MomentLike();
            like.setPost(post);
            like.setUser(currentUser);
            return momentLikeRepository.save(like);
        });
        return assemblePost(post, currentUser);
    }

    @Transactional
    public MomentDtos.MomentPostResponse unlike(Long postId) {
        User currentUser = currentUser();
        MomentPost post = requireVisiblePost(postId, currentUser);
        momentLikeRepository.findByPostIdAndUser(postId, currentUser)
            .ifPresent(momentLikeRepository::delete);
        return assemblePost(post, currentUser);
    }

    @Transactional
    public MomentDtos.MomentPostResponse comment(Long postId, MomentDtos.CreateCommentRequest request) {
        User currentUser = currentUser();
        MomentPost post = requireVisiblePost(postId, currentUser);
        MomentComment comment = new MomentComment();
        comment.setPost(post);
        comment.setAuthor(currentUser);
        comment.setContent(request.content().trim());
        momentCommentRepository.save(comment);
        return assemblePost(post, currentUser);
    }

    @Transactional
    public MomentDtos.MomentPostResponse deleteComment(Long postId, Long commentId) {
        User currentUser = currentUser();
        MomentPost post = requireVisiblePost(postId, currentUser);
        MomentComment comment = momentCommentRepository.findByIdAndPostId(commentId, postId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Comment not found"));
        boolean ownComment = Objects.equals(comment.getAuthor().getId(), currentUser.getId());
        boolean ownPost = Objects.equals(post.getAuthor().getId(), currentUser.getId());
        if (!ownComment && !ownPost) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cannot delete this comment");
        }
        momentCommentRepository.delete(comment);
        return assemblePost(post, currentUser);
    }

    @Transactional
    public void delete(Long postId) {
        User currentUser = currentUser();
        MomentPost post = momentPostRepository.findByIdAndDeletedFalse(postId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Moment not found"));
        if (!Objects.equals(post.getAuthor().getId(), currentUser.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cannot delete others' moments");
        }
        post.setDeleted(true);
        post.setPinned(false);
        post.setPinnedAt(null);
        momentLikeRepository.deleteByPostId(postId);
        momentCommentRepository.deleteByPostId(postId);
        momentPostImageRepository.deleteByPostId(postId);
    }

    private User currentUser() {
        return userService.requireUser(SecurityUtils.currentUser().getId());
    }

    private MomentPost requireVisiblePost(Long postId, User currentUser) {
        MomentPost post = momentPostRepository.findByIdAndDeletedFalse(postId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Moment not found"));
        ensureCanViewAuthor(currentUser, post.getAuthor());
        if (!canViewPost(currentUser, post)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "No permission to view this moment");
        }
        return post;
    }

    private void ensureCanViewAuthor(User viewer, User author) {
        if (Objects.equals(viewer.getId(), author.getId())) {
            return;
        }
        if (!isMutualVisibleFriend(viewer, author)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "No permission to view this user's moments");
        }
    }

    private List<User> visibleFriends(User currentUser) {
        return friendshipRepository.findByOwner(currentUser).stream()
            .filter(friendship -> !friendship.isBlocked())
            .map(Friendship::getFriend)
            .filter(friend -> isMutualVisibleFriend(currentUser, friend))
            .sorted(Comparator.comparing(User::getId))
            .toList();
    }

    private boolean isMutualVisibleFriend(User left, User right) {
        Friendship leftToRight = friendshipRepository.findByOwnerAndFriend(left, right).orElse(null);
        Friendship rightToLeft = friendshipRepository.findByOwnerAndFriend(right, left).orElse(null);
        return leftToRight != null && rightToLeft != null && !leftToRight.isBlocked() && !rightToLeft.isBlocked();
    }

    private boolean canViewPost(User viewer, MomentPost post) {
        if (Objects.equals(viewer.getId(), post.getAuthor().getId())) {
            return true;
        }
        if (!isMutualVisibleFriend(viewer, post.getAuthor())) {
            return false;
        }
        if (!withinGlobalVisibilityWindow(viewer, post)) {
            return false;
        }
        return switch (post.getAudienceMode() == null ? MomentAudienceMode.ALL_FRIENDS : post.getAudienceMode()) {
            case ALL_FRIENDS -> true;
            case INCLUDE_ONLY -> post.getAudienceUserIds() != null && post.getAudienceUserIds().contains(viewer.getId());
            case EXCLUDE_LIST -> post.getAudienceUserIds() == null || !post.getAudienceUserIds().contains(viewer.getId());
        };
    }

    private boolean withinGlobalVisibilityWindow(User viewer, MomentPost post) {
        if (Objects.equals(viewer.getId(), post.getAuthor().getId())) {
            return true;
        }
        MomentVisibilityWindow window = post.getAuthor().getMomentVisibilityWindow();
        if (window == null || window == MomentVisibilityWindow.ALL) {
            return true;
        }
        if (window == MomentVisibilityWindow.PRIVATE) {
            return false;
        }
        LocalDateTime createdAt = post.getCreatedAt();
        LocalDateTime now = LocalDateTime.now();
        return switch (window) {
            case THREE_DAYS -> createdAt != null && !createdAt.isBefore(now.minusDays(3));
            case ONE_MONTH -> createdAt != null && !createdAt.isBefore(now.minusMonths(1));
            case SIX_MONTHS -> createdAt != null && !createdAt.isBefore(now.minusMonths(6));
            case ALL, PRIVATE -> true;
        };
    }

    private List<String> normalizeImageUrls(List<String> imageUrls) {
        if (imageUrls == null || imageUrls.isEmpty()) {
            return List.of();
        }
        return imageUrls.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .limit(9)
            .toList();
    }

    private List<Long> normalizeAudienceUserIds(User currentUser, List<Long> audienceUserIds) {
        if (audienceUserIds == null || audienceUserIds.isEmpty()) {
            return List.of();
        }
        Set<Long> friendIds = visibleFriends(currentUser).stream()
            .map(User::getId)
            .collect(Collectors.toSet());
        List<Long> normalized = audienceUserIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        boolean invalid = normalized.stream().anyMatch(userId -> !friendIds.contains(userId));
        if (invalid) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Audience users must be current visible friends");
        }
        return normalized;
    }

    private List<MomentDtos.MomentPostResponse> assemblePosts(List<MomentPost> posts, User currentUser) {
        if (posts.isEmpty()) {
            return List.of();
        }
        List<Long> postIds = posts.stream().map(MomentPost::getId).toList();

        Map<Long, List<MomentDtos.MomentImage>> imagesByPost = momentPostImageRepository.findByPostIdInOrderBySortOrderAscIdAsc(postIds).stream()
            .collect(Collectors.groupingBy(
                image -> image.getPost().getId(),
                LinkedHashMap::new,
                Collectors.mapping(this::toImage, Collectors.toList())));

        Map<Long, List<MomentDtos.MomentCommentResponse>> commentsByPost = momentCommentRepository.findByPostIdInOrderByCreatedAtAsc(postIds).stream()
            .collect(Collectors.groupingBy(
                comment -> comment.getPost().getId(),
                LinkedHashMap::new,
                Collectors.mapping(comment -> toCommentResponse(comment, currentUser), Collectors.toList())));

        Map<Long, List<MomentLike>> likesByPost = momentLikeRepository.findByPostIdInOrderByCreatedAtAsc(postIds).stream()
            .collect(Collectors.groupingBy(like -> like.getPost().getId(), LinkedHashMap::new, Collectors.toList()));

        return posts.stream()
            .map(post -> toPostResponse(
                post,
                currentUser,
                imagesByPost.getOrDefault(post.getId(), List.of()),
                commentsByPost.getOrDefault(post.getId(), List.of()),
                likesByPost.getOrDefault(post.getId(), List.of())))
            .toList();
    }

    private MomentDtos.MomentPostResponse assemblePost(MomentPost post, User currentUser) {
        List<MomentDtos.MomentImage> images = momentPostImageRepository.findByPostIdOrderBySortOrderAscIdAsc(post.getId()).stream()
            .map(this::toImage)
            .toList();
        List<MomentDtos.MomentCommentResponse> comments = momentCommentRepository.findByPostIdOrderByCreatedAtAsc(post.getId()).stream()
            .map(comment -> toCommentResponse(comment, currentUser))
            .toList();
        List<MomentLike> likes = momentLikeRepository.findByPostIdOrderByCreatedAtAsc(post.getId());
        return toPostResponse(post, currentUser, images, comments, likes);
    }

    private MomentDtos.MomentPostResponse toPostResponse(
        MomentPost post,
        User currentUser,
        List<MomentDtos.MomentImage> images,
        List<MomentDtos.MomentCommentResponse> comments,
        List<MomentLike> likes
    ) {
        List<MomentDtos.MomentLikeUser> likeUsers = likes.stream()
            .map(like -> new MomentDtos.MomentLikeUser(like.getUser().getId(), like.getUser().getNickname()))
            .toList();
        boolean likedByCurrentUser = likes.stream().anyMatch(like -> Objects.equals(like.getUser().getId(), currentUser.getId()));
        return new MomentDtos.MomentPostResponse(
            post.getId(),
            toAuthor(post.getAuthor()),
            post.getContent(),
            images,
            new MomentDtos.MomentLikeSummary(likeUsers.size(), likedByCurrentUser, likeUsers),
            comments,
            Objects.equals(post.getAuthor().getId(), currentUser.getId()),
            post.isPinned(),
            post.getCreatedAt());
    }

    private MomentDtos.MomentAuthor toAuthor(User user) {
        return new MomentDtos.MomentAuthor(
            user.getId(),
            user.getUsername(),
            user.getNickname(),
            user.getAvatarUrl(),
            user.getSignature());
    }

    private MomentDtos.MomentImage toImage(MomentPostImage image) {
        return new MomentDtos.MomentImage(image.getId(), image.getImageUrl(), image.getSortOrder());
    }

    private MomentDtos.MomentCommentResponse toCommentResponse(MomentComment comment, User currentUser) {
        boolean deletable = Objects.equals(comment.getAuthor().getId(), currentUser.getId())
            || Objects.equals(comment.getPost().getAuthor().getId(), currentUser.getId());
        return new MomentDtos.MomentCommentResponse(
            comment.getId(),
            toAuthor(comment.getAuthor()),
            comment.getContent(),
            comment.getCreatedAt(),
            deletable);
    }

    private MomentDtos.MomentDraftResponse toDraftResponse(MomentDraft draft) {
        return new MomentDtos.MomentDraftResponse(
            draft.getContent(),
            draft.getImageUrls() == null ? List.of() : draft.getImageUrls(),
            draft.getAudienceMode(),
            draft.getAudienceUserIds() == null ? List.of() : draft.getAudienceUserIds(),
            draft.getUpdatedAt());
    }

    private MomentDtos.MomentInteractionResponse toInteractionResponse(MomentLike like, LocalDateTime lastReadAt) {
        return new MomentDtos.MomentInteractionResponse(
            "like-" + like.getId(),
            "LIKE",
            like.getPost().getId(),
            buildPostPreview(like.getPost().getContent()),
            new MomentDtos.MomentInteractionActor(
                like.getUser().getId(),
                like.getUser().getUsername(),
                like.getUser().getNickname(),
                like.getUser().getAvatarUrl()
            ),
            null,
            like.getCreatedAt(),
            isInteractionRead(like.getCreatedAt(), lastReadAt)
        );
    }

    private MomentDtos.MomentInteractionResponse toInteractionResponse(MomentComment comment, LocalDateTime lastReadAt) {
        return new MomentDtos.MomentInteractionResponse(
            "comment-" + comment.getId(),
            "COMMENT",
            comment.getPost().getId(),
            buildPostPreview(comment.getPost().getContent()),
            new MomentDtos.MomentInteractionActor(
                comment.getAuthor().getId(),
                comment.getAuthor().getUsername(),
                comment.getAuthor().getNickname(),
                comment.getAuthor().getAvatarUrl()
            ),
            comment.getContent(),
            comment.getCreatedAt(),
            isInteractionRead(comment.getCreatedAt(), lastReadAt)
        );
    }

    private boolean isInteractionRead(LocalDateTime createdAt, LocalDateTime lastReadAt) {
        return lastReadAt != null && createdAt != null && !createdAt.isAfter(lastReadAt);
    }

    private String buildPostPreview(String content) {
        if (content == null || content.isBlank()) {
            return "图片动态";
        }
        return content.length() > 80 ? content.substring(0, 80) : content;
    }
}
