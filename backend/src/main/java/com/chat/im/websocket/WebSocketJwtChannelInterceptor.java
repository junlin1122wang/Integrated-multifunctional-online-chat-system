package com.chat.im.websocket;

import com.chat.im.security.JwtService;
import com.chat.im.security.LoginUser;
import com.chat.im.security.LoginUserDetailsService;
import io.jsonwebtoken.Claims;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class WebSocketJwtChannelInterceptor implements ChannelInterceptor {

    private static final List<String> AUTHORIZATION_HEADER_NAMES = List.of("Authorization", "authorization");
    private static final Pattern USER_EVENT_TOPIC_PATTERN = Pattern.compile("^/topic/user\\.([^/]+)\\.events$");

    private final JwtService jwtService;
    private final LoginUserDetailsService loginUserDetailsService;
    private final Map<String, Principal> sessionPrincipals = new ConcurrentHashMap<>();

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        if (accessor == null) {
            return message;
        }
        accessor.setLeaveMutable(true);
        boolean mutated = false;
        String authorization = resolveAuthorizationHeader(accessor);
        if (authorization != null && authorization.startsWith("Bearer ")) {
            mutated = authenticate(accessor, authorization) || mutated;
        }
        if (StompCommand.DISCONNECT.equals(accessor.getCommand()) && accessor.getSessionId() != null) {
            sessionPrincipals.remove(accessor.getSessionId());
            log.info("ws DISCONNECT sessionId={}", accessor.getSessionId());
        }
        if (accessor.getUser() == null && accessor.getSessionId() != null) {
            Principal principal = sessionPrincipals.get(accessor.getSessionId());
            if (principal != null) {
                accessor.setUser(principal);
                mutated = true;
                log.info(
                    "ws {} restored principal from session map sessionId={}, username={}",
                    accessor.getCommand(),
                    accessor.getSessionId(),
                    principal.getName()
                );
            }
        }
        if (accessor.getUser() == null && accessor.getSessionAttributes() != null) {
            Object principal = accessor.getSessionAttributes().get("ws_principal");
            if (principal instanceof Principal restored) {
                accessor.setUser(restored);
                mutated = true;
                log.info(
                    "ws {} restored principal from session attributes sessionId={}, username={}",
                    accessor.getCommand(),
                    accessor.getSessionId(),
                    restored.getName()
                );
            }
        }
        validateUserEventSubscription(accessor);
        log.info(
            "ws {} sessionId={}, user={}, destination={}, hasSessionAttributes={}",
            accessor.getCommand(),
            accessor.getSessionId(),
            accessor.getUser() == null ? null : accessor.getUser().getName(),
            accessor.getDestination(),
            accessor.getSessionAttributes() != null
        );
        return mutated ? rebuildMessage(message, accessor) : message;
    }

    private void validateUserEventSubscription(StompHeaderAccessor accessor) {
        if (!StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            return;
        }
        String destination = accessor.getDestination();
        if (destination == null || destination.isBlank()) {
            return;
        }
        Matcher matcher = USER_EVENT_TOPIC_PATTERN.matcher(destination);
        if (!matcher.matches()) {
            return;
        }
        Principal principal = accessor.getUser();
        String requestedUsername = matcher.group(1);
        if (principal != null && requestedUsername.equals(principal.getName())) {
            return;
        }
        log.warn(
            "ws SUBSCRIBE denied sessionId={}, user={}, destination={}",
            accessor.getSessionId(),
            principal == null ? null : principal.getName(),
            destination
        );
        throw new IllegalStateException("Forbidden user event subscription");
    }

    private Message<?> rebuildMessage(Message<?> message, StompHeaderAccessor accessor) {
        return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
    }

    private boolean authenticate(StompHeaderAccessor accessor, String authorization) {
        Claims claims = jwtService.parse(authorization.substring(7));
        LoginUser user = loginUserDetailsService.loadUserByUsername(claims.getSubject());
        WebSocketPrincipal principal = new WebSocketPrincipal(user);
        accessor.setUser(principal);
        if (accessor.getSessionId() != null) {
            sessionPrincipals.put(accessor.getSessionId(), principal);
        }
        Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
        if (sessionAttributes == null) {
            sessionAttributes = new HashMap<>();
            accessor.setSessionAttributes(sessionAttributes);
        }
        sessionAttributes.put("ws_principal", principal);
        sessionAttributes.put("ws_authorized_username", principal.getName());
        log.info(
            "ws {} authenticated sessionId={}, username={}, nativeHeaders={}",
            accessor.getCommand(),
            accessor.getSessionId(),
            principal.getName(),
            accessor.toNativeHeaderMap().keySet()
        );
        return true;
    }

    private String resolveAuthorizationHeader(StompHeaderAccessor accessor) {
        for (String headerName : AUTHORIZATION_HEADER_NAMES) {
            String value = accessor.getFirstNativeHeader(headerName);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
