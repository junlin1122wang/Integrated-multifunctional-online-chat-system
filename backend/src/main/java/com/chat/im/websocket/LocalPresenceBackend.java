package com.chat.im.websocket;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.presence", name = "backend", havingValue = "local", matchIfMissing = true)
public class LocalPresenceBackend implements PresenceBackend {

    private final Map<String, String> sessionUsers = new ConcurrentHashMap<>();
    private final Map<String, Integer> userSessionCounts = new ConcurrentHashMap<>();

    @Override
    public boolean registerSession(String sessionId, String username) {
        if (sessionId == null || username == null || username.isBlank()) {
            return false;
        }
        if (sessionUsers.putIfAbsent(sessionId, username) != null) {
            return false;
        }
        return userSessionCounts.merge(username, 1, Integer::sum) == 1;
    }

    @Override
    public UnregisterResult unregisterSession(String sessionId) {
        if (sessionId == null) {
            return new UnregisterResult(null, false);
        }
        String username = sessionUsers.remove(sessionId);
        if (username == null) {
            return new UnregisterResult(null, false);
        }
        Integer remaining = userSessionCounts.computeIfPresent(username, (key, value) -> value > 1 ? value - 1 : null);
        return new UnregisterResult(username, remaining == null);
    }

    @Override
    public boolean hasActiveSession(String username) {
        if (username == null || username.isBlank()) {
            return false;
        }
        return userSessionCounts.containsKey(username);
    }
}
