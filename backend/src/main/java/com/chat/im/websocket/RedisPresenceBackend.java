package com.chat.im.websocket;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.presence", name = "backend", havingValue = "redis")
public class RedisPresenceBackend implements PresenceBackend {

    private static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate stringRedisTemplate;

    public RedisPresenceBackend(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean registerSession(String sessionId, String username) {
        if (sessionId == null || username == null || username.isBlank()) {
            return false;
        }
        String sessionKey = sessionKey(sessionId);
        String userKey = userKey(username);
        Boolean created = stringRedisTemplate.opsForValue().setIfAbsent(sessionKey, username, TTL);
        if (!Boolean.TRUE.equals(created)) {
            return false;
        }
        Long count = stringRedisTemplate.opsForValue().increment(userKey);
        stringRedisTemplate.expire(userKey, TTL);
        return count != null && count == 1L;
    }

    @Override
    public UnregisterResult unregisterSession(String sessionId) {
        if (sessionId == null) {
            return new UnregisterResult(null, false);
        }
        String sessionKey = sessionKey(sessionId);
        String username = stringRedisTemplate.opsForValue().get(sessionKey);
        if (username == null) {
            return new UnregisterResult(null, false);
        }
        stringRedisTemplate.delete(sessionKey);
        Long count = stringRedisTemplate.opsForValue().decrement(userKey(username));
        if (count == null || count <= 0L) {
            stringRedisTemplate.delete(userKey(username));
            return new UnregisterResult(username, true);
        }
        return new UnregisterResult(username, false);
    }

    @Override
    public boolean hasActiveSession(String username) {
        if (username == null || username.isBlank()) {
            return false;
        }
        String value = stringRedisTemplate.opsForValue().get(userKey(username));
        if (value == null) {
            return false;
        }
        try {
            return Long.parseLong(value) > 0L;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private String sessionKey(String sessionId) {
        return "presence:session:" + sessionId;
    }

    private String userKey(String username) {
        return "presence:user:" + username;
    }
}
