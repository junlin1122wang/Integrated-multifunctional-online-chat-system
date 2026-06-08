package com.chat.im.websocket;

import com.chat.im.common.enums.WsEventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class WsEventPublisher {

    private final SimpMessagingTemplate simpMessagingTemplate;

    public void publishConversationEvent(WsEventType type, Long conversationId, Object payload) {
        if (type == WsEventType.CALL_INVITE || type == WsEventType.CALL_RESPONSE || type == WsEventType.CALL_SIGNAL || type == WsEventType.CALL_ENDED) {
            log.info("publish conversation event type={}, conversationId={}, payload={}", type, conversationId, payload);
        }
        simpMessagingTemplate.convertAndSend("/topic/conversation." + conversationId, new WsDtos.WsEvent(type, conversationId, payload));
    }

    public void publishPresenceEvent(WsEventType type, Object payload) {
        simpMessagingTemplate.convertAndSend("/topic/presence", new WsDtos.WsEvent(type, 0L, payload));
    }

    public void publishUserEvent(String username, WsEventType type, Long conversationId, Object payload) {
        if (type == WsEventType.CALL_INVITE || type == WsEventType.CALL_RESPONSE || type == WsEventType.CALL_ENDED) {
            log.info("publish user event type={}, username={}, conversationId={}, payload={}", type, username, conversationId, payload);
        }
        WsDtos.WsEvent event = new WsDtos.WsEvent(type, conversationId, payload);
        // Publish to both destinations so older queue-based clients and newer topic-based
        // clients can receive the same user-scoped event during rollout.
        simpMessagingTemplate.convertAndSendToUser(username, "/queue/events", event);
        simpMessagingTemplate.convertAndSend("/topic/user." + username + ".events", event);
    }
}
