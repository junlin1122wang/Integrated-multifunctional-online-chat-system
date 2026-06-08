package com.chat.im.websocket;

import com.chat.im.common.enums.WsEventType;

public final class WsDtos {

    private WsDtos() {
    }

    public record WsEvent(WsEventType type, Long conversationId, Object payload) {
    }
}
