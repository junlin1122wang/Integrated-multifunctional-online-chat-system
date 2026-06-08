package com.chat.im.moment;

import com.chat.im.common.enums.MomentAudienceMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public final class MomentDtos {

    private MomentDtos() {
    }

    public record CreateMomentRequest(
        @NotBlank(message = "动态内容不能为空")
        @Size(max = 2000, message = "动态内容不能超过2000字")
        String content,
        List<@NotBlank(message = "图片地址不能为空") String> imageUrls,
        MomentAudienceMode audienceMode,
        List<Long> audienceUserIds
    ) {
    }

    public record SaveMomentDraftRequest(
        @Size(max = 2000, message = "动态内容不能超过2000字")
        String content,
        List<@NotBlank(message = "图片地址不能为空") String> imageUrls,
        MomentAudienceMode audienceMode,
        List<Long> audienceUserIds
    ) {
    }

    public record MomentDraftResponse(
        String content,
        List<String> imageUrls,
        MomentAudienceMode audienceMode,
        List<Long> audienceUserIds,
        LocalDateTime updatedAt
    ) {
    }

    public record PinMomentRequest(boolean pinned) {
    }

    public record CreateCommentRequest(
        @NotBlank(message = "评论内容不能为空")
        @Size(max = 500, message = "评论内容不能超过500字")
        String content
    ) {
    }

    public record MomentAuthor(
        Long id,
        String username,
        String nickname,
        String avatarUrl,
        String signature
    ) {
    }

    public record MomentImage(
        Long id,
        String imageUrl,
        Integer sortOrder
    ) {
    }

    public record MomentCommentResponse(
        Long id,
        MomentAuthor author,
        String content,
        LocalDateTime createdAt,
        boolean deletableByCurrentUser
    ) {
    }

    public record MomentLikeUser(
        Long userId,
        String nickname
    ) {
    }

    public record MomentLikeSummary(
        int count,
        boolean likedByCurrentUser,
        List<MomentLikeUser> users
    ) {
    }

    public record MomentPostResponse(
        Long id,
        MomentAuthor author,
        String content,
        List<MomentImage> images,
        MomentLikeSummary likeSummary,
        List<MomentCommentResponse> comments,
        boolean ownedByCurrentUser,
        boolean pinned,
        LocalDateTime createdAt
    ) {
    }

    public record MomentInteractionActor(
        Long userId,
        String username,
        String nickname,
        String avatarUrl
    ) {
    }

    public record MomentInteractionResponse(
        String interactionId,
        String type,
        Long postId,
        String postPreview,
        MomentInteractionActor actor,
        String commentContent,
        LocalDateTime createdAt,
        boolean read
    ) {
    }
}
