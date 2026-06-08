package com.chat.im.websocket;

import com.chat.im.security.LoginUser;
import java.security.Principal;

public record WebSocketPrincipal(LoginUser loginUser) implements Principal {

    @Override
    public String getName() {
        return loginUser.getUsername();
    }
}
