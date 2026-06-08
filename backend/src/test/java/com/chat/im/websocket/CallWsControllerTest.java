package com.chat.im.websocket;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.security.Principal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CallWsControllerTest {

    @Mock
    private CallService callService;

    @Mock
    private UserService userService;

    @Test
    void inviteDelegatesToCallService() {
        User user = user("caller");
        when(userService.requireByUsername("caller")).thenReturn(user);
        CallWsController controller = new CallWsController(callService, userService);
        CallWsDtos.InviteRequest request = new CallWsDtos.InviteRequest(12L, "video");

        controller.invite(request, principal("caller"));

        verify(callService).invite(user, request);
    }

    @Test
    void respondDelegatesToCallService() {
        User user = user("callee");
        when(userService.requireByUsername("callee")).thenReturn(user);
        CallWsController controller = new CallWsController(callService, userService);
        CallWsDtos.ResponseRequest request = new CallWsDtos.ResponseRequest("session-1", 12L, true, null);

        controller.respond(request, principal("callee"));

        verify(callService).respond(user, request);
    }

    @Test
    void signalDelegatesToCallService() {
        User user = user("caller");
        when(userService.requireByUsername("caller")).thenReturn(user);
        CallWsController controller = new CallWsController(callService, userService);
        CallWsDtos.SignalRequest request = new CallWsDtos.SignalRequest("session-1", 12L, "offer", "sdp", null, null, null);

        controller.signal(request, principal("caller"));

        verify(callService).signal(user, request);
    }

    @Test
    void endDelegatesToCallService() {
        User user = user("caller");
        when(userService.requireByUsername("caller")).thenReturn(user);
        CallWsController controller = new CallWsController(callService, userService);
        CallWsDtos.EndRequest request = new CallWsDtos.EndRequest("session-1", 12L, "hangup");

        controller.end(request, principal("caller"));

        verify(callService).end(user, request);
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
