package com.chat.im.websocket;

import com.chat.im.user.User;
import com.chat.im.user.UserService;
import jakarta.validation.Valid;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;

@Controller
@RequiredArgsConstructor
public class CallWsController {

    private final CallService callService;
    private final UserService userService;

    @MessageMapping("/calls.invite")
    public void invite(@Valid CallWsDtos.InviteRequest request, Principal principal) {
        callService.invite(resolveUser(principal), request);
    }

    @MessageMapping("/calls.respond")
    public void respond(@Valid CallWsDtos.ResponseRequest request, Principal principal) {
        callService.respond(resolveUser(principal), request);
    }

    @MessageMapping("/calls.signal")
    public void signal(@Valid CallWsDtos.SignalRequest request, Principal principal) {
        callService.signal(resolveUser(principal), request);
    }

    @MessageMapping("/calls.end")
    public void end(@Valid CallWsDtos.EndRequest request, Principal principal) {
        callService.end(resolveUser(principal), request);
    }

    private User resolveUser(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new IllegalStateException("WebSocket user is not authenticated");
        }
        return userService.requireByUsername(principal.getName());
    }
}
