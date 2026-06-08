package com.chat.im.websocket;

public interface PresenceBackend {

    boolean registerSession(String sessionId, String username);

    UnregisterResult unregisterSession(String sessionId);

    boolean hasActiveSession(String username);

    record UnregisterResult(String username, boolean becameOffline) {
    }
}
