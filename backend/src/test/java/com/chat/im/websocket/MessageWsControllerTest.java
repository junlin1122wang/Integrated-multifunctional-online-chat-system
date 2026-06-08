package com.chat.im.websocket;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chat.im.common.enums.ContentType;
import com.chat.im.message.MessageDtos;
import com.chat.im.message.MessageService;
import com.chat.im.message.MessageWsDtos;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.security.Principal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MessageWsControllerTest {

    @Mock
    private MessageService messageService;

    @Mock
    private UserService userService;

    @Test
    void sendDelegatesToMessageServiceWithAuthenticatedUser() {
        User user = user("ws_sender");
        when(userService.requireByUsername("ws_sender")).thenReturn(user);
        MessageWsController controller = new MessageWsController(messageService, userService);

        controller.send(
            new MessageDtos.SendMessageRequest(10L, ContentType.TEXT, "hello", List.of(), null),
            principal("ws_sender"));

        verify(messageService).send(user, new MessageDtos.SendMessageRequest(10L, ContentType.TEXT, "hello", List.of(), null));
    }

    @Test
    void markReadDelegatesToMessageServiceWithAuthenticatedUser() {
        User user = user("ws_reader");
        when(userService.requireByUsername("ws_reader")).thenReturn(user);
        MessageWsController controller = new MessageWsController(messageService, userService);

        controller.markRead(new MessageWsDtos.MarkReadRequest(20L, 99L), principal("ws_reader"));

        verify(messageService).markConversationRead(user, 20L, 99L);
    }

    @Test
    void recallDelegatesToMessageServiceWithAuthenticatedUser() {
        User user = user("ws_recaller");
        when(userService.requireByUsername("ws_recaller")).thenReturn(user);
        MessageWsController controller = new MessageWsController(messageService, userService);

        controller.recall(new MessageWsDtos.RecallMessageRequest(55L), principal("ws_recaller"));

        verify(messageService).recall(user, 55L);
    }

    @Test
    void typingDelegatesToMessageServiceWithAuthenticatedUser() {
        User user = user("ws_typer");
        when(userService.requireByUsername("ws_typer")).thenReturn(user);
        MessageWsController controller = new MessageWsController(messageService, userService);
        MessageWsDtos.TypingRequest request = new MessageWsDtos.TypingRequest(88L, true);

        controller.typing(request, principal("ws_typer"));

        verify(messageService).updateTyping(user, request);
    }

    private Principal principal(String name) {
        return () -> name;
    }

    private User user(String username) {
        User user = new User();
        user.setUsername(username);
        return user;
    }
}
