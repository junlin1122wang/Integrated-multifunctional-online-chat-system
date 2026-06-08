package com.chat.im.websocket;

import com.chat.im.common.enums.UserStatus;
import com.chat.im.common.enums.WsEventType;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import java.security.Principal;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Service
@RequiredArgsConstructor
public class PresenceService {

    private static final Duration OFFLINE_GRACE_PERIOD = Duration.ofSeconds(3);

    private final UserRepository userRepository;
    private final WsEventPublisher wsEventPublisher;
    private final PresenceBackend presenceBackend;
    private final SimpUserRegistry simpUserRegistry;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, ScheduledFuture<?>> pendingOfflineTasks = new ConcurrentHashMap<>();

    @EventListener
    public void handleSessionConnected(SessionConnectedEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        Principal principal = accessor.getUser();
        registerSession(accessor.getSessionId(), principal == null ? null : principal.getName());
    }

    @EventListener
    public void handleSessionDisconnected(SessionDisconnectEvent event) {
        unregisterSession(event.getSessionId());
    }

    void registerSession(String sessionId, String username) {
        cancelPendingOffline(username);
        if (presenceBackend.registerSession(sessionId, username)) {
            updateStatus(username, UserStatus.ONLINE);
        }
    }

    void unregisterSession(String sessionId) {
        if (sessionId == null) {
            return;
        }
        PresenceBackend.UnregisterResult result = presenceBackend.unregisterSession(sessionId);
        if (result.becameOffline() && result.username() != null) {
            scheduleOffline(result.username());
        }
    }

    public void markOnline(User user) {
        UserStatus preferredStatus = user == null ? UserStatus.ONLINE : resolveOnlineStatus(user.getStatus());
        updateStatus(user, preferredStatus);
    }

    void publishPresence(User user) {
        ConversationEventPayloads.PresenceChangedPayload payload =
            new ConversationEventPayloads.PresenceChangedPayload(user.getId(), user.getUsername(), user.getStatus());
        wsEventPublisher.publishPresenceEvent(WsEventType.PRESENCE_CHANGED, payload);
    }

    @PreDestroy
    void shutdownScheduler() {
        scheduler.shutdownNow();
    }

    private void scheduleOffline(String username) {
        cancelPendingOffline(username);
        ScheduledFuture<?> task = scheduler.schedule(() -> {
            pendingOfflineTasks.remove(username);
            if (hasKnownActiveSession(username)) {
                return;
            }
            updateStatus(username, UserStatus.OFFLINE);
        }, OFFLINE_GRACE_PERIOD.toMillis(), TimeUnit.MILLISECONDS);
        pendingOfflineTasks.put(username, task);
    }

    private void cancelPendingOffline(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        ScheduledFuture<?> task = pendingOfflineTasks.remove(username);
        if (task != null) {
            task.cancel(false);
        }
    }

    private boolean hasKnownActiveSession(String username) {
        if (presenceBackend.hasActiveSession(username)) {
            return true;
        }
        if (username == null || username.isBlank()) {
            return false;
        }
        SimpUser user = simpUserRegistry.getUser(username);
        return user != null && user.hasSessions();
    }

    private void updateStatus(String username, UserStatus status) {
        userRepository.findByUsername(username).ifPresent(user -> {
            UserStatus resolvedStatus = status == UserStatus.ONLINE ? resolveOnlineStatus(user.getStatus()) : status;
            if (user.getStatus() == resolvedStatus) {
                return;
            }
            user.setStatus(resolvedStatus);
            userRepository.save(user);
            publishPresence(user);
        });
    }

    private void updateStatus(User user, UserStatus status) {
        if (user == null) {
            return;
        }
        UserStatus resolvedStatus = status == UserStatus.ONLINE ? resolveOnlineStatus(user.getStatus()) : status;
        if (user.getStatus() == resolvedStatus) {
            return;
        }
        user.setStatus(resolvedStatus);
        userRepository.save(user);
        publishPresence(user);
    }

    private UserStatus resolveOnlineStatus(UserStatus status) {
        if (status == null || status == UserStatus.OFFLINE || status == UserStatus.DISABLED) {
            return UserStatus.ONLINE;
        }
        return status;
    }
}
