package com.chat.im.moment;

import com.chat.im.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/moments")
@RequiredArgsConstructor
public class MomentController {

    private final MomentService momentService;

    @GetMapping("/feed")
    public ApiResponse<List<MomentDtos.MomentPostResponse>> feed() {
        return ApiResponse.ok(momentService.feed());
    }

    @PostMapping
    public ApiResponse<MomentDtos.MomentPostResponse> create(@Valid @RequestBody MomentDtos.CreateMomentRequest request) {
        return ApiResponse.ok("Moment created", momentService.create(request));
    }

    @GetMapping("/draft")
    public ApiResponse<MomentDtos.MomentDraftResponse> draft() {
        return ApiResponse.ok(momentService.draft());
    }

    @GetMapping("/interactions")
    public ApiResponse<List<MomentDtos.MomentInteractionResponse>> interactions() {
        return ApiResponse.ok(momentService.interactions());
    }

    @PostMapping("/interactions/read")
    public ApiResponse<Void> markInteractionsRead() {
        momentService.markInteractionsRead();
        return ApiResponse.okMessage("Moment interactions marked as read");
    }

    @PutMapping("/draft")
    public ApiResponse<MomentDtos.MomentDraftResponse> saveDraft(@Valid @RequestBody MomentDtos.SaveMomentDraftRequest request) {
        return ApiResponse.ok("Moment draft saved", momentService.saveDraft(request));
    }

    @DeleteMapping("/draft")
    public ApiResponse<Void> deleteDraft() {
        momentService.deleteDraft();
        return ApiResponse.okMessage("Moment draft deleted");
    }

    @GetMapping("/users/{userId}")
    public ApiResponse<List<MomentDtos.MomentPostResponse>> userMoments(@PathVariable Long userId) {
        return ApiResponse.ok(momentService.userMoments(userId));
    }

    @PatchMapping("/{postId}/pin")
    public ApiResponse<MomentDtos.MomentPostResponse> pin(
        @PathVariable Long postId,
        @RequestBody MomentDtos.PinMomentRequest request
    ) {
        return ApiResponse.ok("Moment pin updated", momentService.pin(postId, request.pinned()));
    }

    @PostMapping("/{postId}/likes")
    public ApiResponse<MomentDtos.MomentPostResponse> like(@PathVariable Long postId) {
        return ApiResponse.ok("Moment liked", momentService.like(postId));
    }

    @DeleteMapping("/{postId}/likes")
    public ApiResponse<MomentDtos.MomentPostResponse> unlike(@PathVariable Long postId) {
        return ApiResponse.ok("Moment like removed", momentService.unlike(postId));
    }

    @PostMapping("/{postId}/comments")
    public ApiResponse<MomentDtos.MomentPostResponse> comment(
        @PathVariable Long postId,
        @Valid @RequestBody MomentDtos.CreateCommentRequest request
    ) {
        return ApiResponse.ok("Moment commented", momentService.comment(postId, request));
    }

    @DeleteMapping("/{postId}/comments/{commentId}")
    public ApiResponse<MomentDtos.MomentPostResponse> deleteComment(
        @PathVariable Long postId,
        @PathVariable Long commentId
    ) {
        return ApiResponse.ok("Moment comment deleted", momentService.deleteComment(postId, commentId));
    }

    @DeleteMapping("/{postId}")
    public ApiResponse<Void> delete(@PathVariable Long postId) {
        momentService.delete(postId);
        return ApiResponse.okMessage("Moment deleted");
    }
}
