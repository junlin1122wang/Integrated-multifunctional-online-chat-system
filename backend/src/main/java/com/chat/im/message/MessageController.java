package com.chat.im.message;

import com.chat.im.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @PostMapping
    public ApiResponse<MessageDtos.MessageResponse> send(@Valid @RequestBody MessageDtos.SendMessageRequest request) {
        return ApiResponse.ok("Message sent", messageService.send(request));
    }

    @PostMapping("/import")
    public ApiResponse<MessageDtos.ImportMessagesResponse> importMessages(
        @Valid @RequestBody MessageDtos.ImportMessagesRequest request
    ) {
        return ApiResponse.ok("Messages imported", messageService.importMessages(request));
    }

    @GetMapping("/conversations/{conversationId}")
    public ApiResponse<List<MessageDtos.MessageResponse>> list(
        @PathVariable Long conversationId,
        @RequestParam(required = false) Integer page,
        @RequestParam(required = false) Integer size,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to
    ) {
        return ApiResponse.ok(messageService.listConversationMessages(conversationId, page, size, keyword, from, to));
    }

    @GetMapping("/search")
    public ApiResponse<List<MessageDtos.MessageSearchResult>> search(
        @RequestParam String keyword,
        @RequestParam(required = false) Integer limit
    ) {
        return ApiResponse.ok(messageService.searchMessages(keyword, limit));
    }

    @GetMapping("/conversations/{conversationId}/around/{messageId}")
    public ApiResponse<List<MessageDtos.MessageResponse>> around(
        @PathVariable Long conversationId,
        @PathVariable Long messageId,
        @RequestParam(required = false) Integer before,
        @RequestParam(required = false) Integer after
    ) {
        return ApiResponse.ok(messageService.listConversationMessagesAround(conversationId, messageId, before, after));
    }

    @PostMapping("/{messageId}/recall")
    public ApiResponse<MessageDtos.RecallResponse> recall(
        @PathVariable Long messageId,
        @RequestParam(required = false) Long conversationId
    ) {
        return ApiResponse.ok("Message recalled", messageService.recall(messageId, conversationId));
    }

    @DeleteMapping("/{messageId}")
    public ApiResponse<MessageDtos.DeleteMessageResponse> delete(
        @PathVariable Long messageId,
        @RequestParam(required = false) Long conversationId
    ) {
        return ApiResponse.ok("Message deleted", messageService.deleteMessage(messageId, conversationId));
    }

    @DeleteMapping("/conversations/{conversationId}")
    public ApiResponse<MessageDtos.ClearConversationResponse> clearConversation(@PathVariable Long conversationId) {
        return ApiResponse.ok("Conversation messages cleared", messageService.clearConversationMessages(conversationId));
    }
}
