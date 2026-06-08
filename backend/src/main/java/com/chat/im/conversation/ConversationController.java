package com.chat.im.conversation;

import com.chat.im.common.api.ApiResponse;
import com.chat.im.message.MessageService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;
    private final ConversationDraftService conversationDraftService;
    private final MessageService messageService;

    @GetMapping
    public ApiResponse<List<ConversationDtos.ConversationResponse>> list() {
        return ApiResponse.ok(conversationService.listCurrentUserConversations());
    }

    @PostMapping("/{conversationId}/read")
    public ApiResponse<Void> markRead(@PathVariable Long conversationId) {
        messageService.markConversationRead(conversationId);
        return ApiResponse.okMessage("Conversation marked as read");
    }

    @PatchMapping("/{conversationId}/pin")
    public ApiResponse<ConversationDtos.ConversationResponse> pin(
        @PathVariable Long conversationId,
        @RequestBody ConversationDtos.PinConversationRequest request
    ) {
        return ApiResponse.ok("Conversation updated", conversationService.pinConversation(conversationId, request.pinned()));
    }

    @GetMapping("/{conversationId}/draft")
    public ApiResponse<ConversationDtos.ConversationDraftResponse> draft(@PathVariable Long conversationId) {
        return ApiResponse.ok(conversationDraftService.getDraft(conversationId));
    }

    @PutMapping("/{conversationId}/draft")
    public ApiResponse<ConversationDtos.ConversationDraftResponse> saveDraft(
        @PathVariable Long conversationId,
        @Valid @RequestBody ConversationDtos.SaveConversationDraftRequest request
    ) {
        return ApiResponse.ok("Conversation draft saved", conversationDraftService.saveDraft(conversationId, request));
    }

    @DeleteMapping("/{conversationId}/draft")
    public ApiResponse<Void> deleteDraft(@PathVariable Long conversationId) {
        conversationDraftService.deleteDraft(conversationId);
        return ApiResponse.okMessage("Conversation draft deleted");
    }

    @GetMapping("/drafts")
    public ApiResponse<List<ConversationDtos.ConversationDraftResponse>> drafts() {
        return ApiResponse.ok(conversationDraftService.listDrafts());
    }
}
