package com.chat.im.websocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chat.im.common.enums.UserStatus;
import com.chat.im.common.enums.WsEventType;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;

@ExtendWith(MockitoExtension.class)
class PresenceServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private WsEventPublisher wsEventPublisher;

    @Mock
    private PresenceBackend presenceBackend;

    @Mock
    private SimpUserRegistry simpUserRegistry;

    private PresenceService presenceService;

    @BeforeEach
    void setUp() {
        presenceService = new PresenceService(userRepository, wsEventPublisher, presenceBackend, simpUserRegistry);
    }

    @AfterEach
    void tearDown() {
        presenceService.shutdownScheduler();
    }

    @Test
    void registerSessionMarksUserOnlineAndPublishesPresenceTopicEvent() {
        User user = new User();
        user.setId(1L);
        user.setUsername("presence_user");
        user.setStatus(UserStatus.OFFLINE);

        when(presenceBackend.registerSession("session-1", "presence_user")).thenReturn(true);
        when(userRepository.findByUsername("presence_user")).thenReturn(Optional.of(user));

        presenceService.registerSession("session-1", "presence_user");

        assertEquals(UserStatus.ONLINE, user.getStatus());
        verify(userRepository).save(user);
        verify(wsEventPublisher).publishPresenceEvent(eq(WsEventType.PRESENCE_CHANGED), any(ConversationEventPayloads.PresenceChangedPayload.class));
    }

    @Test
    void unregisterSessionMarksUserOfflineAndPublishesPresenceTopicEvent() {
        User user = new User();
        user.setId(2L);
        user.setUsername("presence_user_offline");
        user.setStatus(UserStatus.ONLINE);

        when(presenceBackend.unregisterSession("session-2"))
            .thenReturn(new PresenceBackend.UnregisterResult("presence_user_offline", true));
        when(userRepository.findByUsername("presence_user_offline")).thenReturn(Optional.of(user));
        when(presenceBackend.hasActiveSession("presence_user_offline")).thenReturn(false);

        presenceService.unregisterSession("session-2");

        sleep(3500);

        assertEquals(UserStatus.OFFLINE, user.getStatus());
        verify(userRepository).save(user);
        verify(wsEventPublisher).publishPresenceEvent(eq(WsEventType.PRESENCE_CHANGED), any(ConversationEventPayloads.PresenceChangedPayload.class));
    }

    @Test
    void reconnectWithinGracePeriodDoesNotMarkUserOffline() {
        User user = new User();
        user.setId(3L);
        user.setUsername("presence_user_reconnect");
        user.setStatus(UserStatus.ONLINE);

        when(presenceBackend.unregisterSession("session-3"))
            .thenReturn(new PresenceBackend.UnregisterResult("presence_user_reconnect", true));
        when(presenceBackend.registerSession("session-4", "presence_user_reconnect")).thenReturn(false);

        presenceService.unregisterSession("session-3");
        presenceService.registerSession("session-4", "presence_user_reconnect");

        sleep(3500);

        assertEquals(UserStatus.ONLINE, user.getStatus());
        verify(userRepository, never()).save(user);
    }

    @Test
    void unregisterSessionKeepsUserOnlineWhenWebSocketRegistryStillHasActiveSession() {
        User user = new User();
        user.setId(4L);
        user.setUsername("presence_user_socket");
        user.setStatus(UserStatus.ONLINE);

        when(presenceBackend.unregisterSession("session-5"))
            .thenReturn(new PresenceBackend.UnregisterResult("presence_user_socket", true));
        when(presenceBackend.hasActiveSession("presence_user_socket")).thenReturn(false);
        SimpUser simpUser = mock(SimpUser.class);
        when(simpUser.hasSessions()).thenReturn(true);
        when(simpUserRegistry.getUser("presence_user_socket")).thenReturn(simpUser);

        presenceService.unregisterSession("session-5");

        sleep(3500);

        assertEquals(UserStatus.ONLINE, user.getStatus());
        verify(userRepository, never()).save(user);
        verify(wsEventPublisher, never()).publishPresenceEvent(eq(WsEventType.PRESENCE_CHANGED), any());
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }
}
