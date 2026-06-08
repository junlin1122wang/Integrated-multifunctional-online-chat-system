package com.chat.im.websocket;

import com.chat.im.message.MessageDtos;
import com.chat.im.message.MessageService;
import com.chat.im.message.MessageWsDtos;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import jakarta.validation.Valid;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;

@Controller
@RequiredArgsConstructor
public class MessageWsController {

    private final MessageService messageService;
    private final UserService userService;

    @MessageMapping("/messages.send")
    public void send(@Valid MessageDtos.SendMessageRequest request, Principal principal) {
        messageService.send(resolveUser(principal), request);
    }

    @MessageMapping("/messages.read")
    public void markRead(@Valid MessageWsDtos.MarkReadRequest request, Principal principal) {
        messageService.markConversationRead(resolveUser(principal), request.conversationId(), request.lastReadMessageId());
    }

    @MessageMapping("/messages.recall")
    public void recall(@Valid MessageWsDtos.RecallMessageRequest request, Principal principal) {
        messageService.recall(resolveUser(principal), request.messageId());
    }

    @MessageMapping("/messages.typing")
    public void typing(@Valid MessageWsDtos.TypingRequest request, Principal principal) {
        messageService.updateTyping(resolveUser(principal), request);
    }

    private User resolveUser(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new IllegalStateException("WebSocket user is not authenticated");
        }
        return userService.requireByUsername(principal.getName());
    }
}
