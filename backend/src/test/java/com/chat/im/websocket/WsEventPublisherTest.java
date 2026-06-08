package com.chat.im.websocket;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import com.chat.im.common.enums.WsEventType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

@ExtendWith(MockitoExtension.class)
class WsEventPublisherTest {

    @Mock
    private SimpMessagingTemplate simpMessagingTemplate;

    @Test
    void publishConversationEventUsesConversationTopicDestination() {
        WsEventPublisher publisher = new WsEventPublisher(simpMessagingTemplate);
        publisher.publishConversationEvent(WsEventType.MESSAGE_CREATED, 12L, "payload");

        verify(simpMessagingTemplate).convertAndSend(eq("/topic/conversation.12"), any(WsDtos.WsEvent.class));
    }

    @Test
    void publishUserEventUsesUserQueueDestination() {
        WsEventPublisher publisher = new WsEventPublisher(simpMessagingTemplate);
        publisher.publishUserEvent("alice", WsEventType.PRESENCE_CHANGED, 0L, "payload");

        verify(simpMessagingTemplate).convertAndSendToUser(eq("alice"), eq("/queue/events"), any(WsDtos.WsEvent.class));
        verify(simpMessagingTemplate).convertAndSend(eq("/topic/user.alice.events"), any(WsDtos.WsEvent.class));
    }
}
