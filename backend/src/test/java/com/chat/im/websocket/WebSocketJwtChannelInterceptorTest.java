package com.chat.im.websocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.chat.im.common.enums.RoleName;
import com.chat.im.common.enums.UserStatus;
import com.chat.im.security.JwtService;
import com.chat.im.security.LoginUser;
import com.chat.im.security.LoginUserDetailsService;
import io.jsonwebtoken.Claims;
import java.security.Principal;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;

@ExtendWith(MockitoExtension.class)
class WebSocketJwtChannelInterceptorTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private LoginUserDetailsService loginUserDetailsService;

    @Test
    void connectAcceptsLowercaseAuthorizationHeader() {
        Claims claims = mock(Claims.class);
        LoginUser user = new LoginUser(1L, "alice", "secret", RoleName.USER, UserStatus.ONLINE);
        when(jwtService.parse("token-123")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("alice");
        when(loginUserDetailsService.loadUserByUsername("alice")).thenReturn(user);

        WebSocketJwtChannelInterceptor interceptor = new WebSocketJwtChannelInterceptor(jwtService, loginUserDetailsService);
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setSessionId("session-1");
        accessor.setSessionAttributes(new HashMap<>());
        accessor.setNativeHeader("authorization", "Bearer token-123");
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        Message<?> intercepted = interceptor.preSend(message, mock(MessageChannel.class));
        StompHeaderAccessor interceptedAccessor = StompHeaderAccessor.wrap(intercepted);

        Principal principal = interceptedAccessor.getUser();
        assertNotNull(principal);
        assertInstanceOf(WebSocketPrincipal.class, principal);
        assertEquals("alice", principal.getName());
        assertEquals("alice", ((WebSocketPrincipal) principal).loginUser().getUsername());
        assertEquals("alice", ((Principal) interceptedAccessor.getSessionAttributes().get("ws_principal")).getName());
    }

    @Test
    void restoresPrincipalForLaterFramesBySessionId() {
        Claims claims = mock(Claims.class);
        LoginUser user = new LoginUser(2L, "bob", "secret", RoleName.USER, UserStatus.ONLINE);
        when(jwtService.parse("token-456")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("bob");
        when(loginUserDetailsService.loadUserByUsername("bob")).thenReturn(user);

        WebSocketJwtChannelInterceptor interceptor = new WebSocketJwtChannelInterceptor(jwtService, loginUserDetailsService);

        StompHeaderAccessor connectAccessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        connectAccessor.setSessionId("session-2");
        connectAccessor.setSessionAttributes(new HashMap<>());
        connectAccessor.setNativeHeader("Authorization", "Bearer token-456");
        Message<byte[]> connectMessage = MessageBuilder.createMessage(new byte[0], connectAccessor.getMessageHeaders());
        interceptor.preSend(connectMessage, mock(MessageChannel.class));

        StompHeaderAccessor sendAccessor = StompHeaderAccessor.create(StompCommand.SEND);
        sendAccessor.setSessionId("session-2");
        Message<byte[]> sendMessage = MessageBuilder.createMessage(new byte[0], sendAccessor.getMessageHeaders());

        Message<?> intercepted = interceptor.preSend(sendMessage, mock(MessageChannel.class));
        StompHeaderAccessor interceptedAccessor = StompHeaderAccessor.wrap(intercepted);

        assertNotNull(interceptedAccessor.getUser());
        assertEquals("bob", interceptedAccessor.getUser().getName());
    }

    @Test
    void subscribeAllowsOwnUserEventTopic() {
        Claims claims = mock(Claims.class);
        LoginUser user = new LoginUser(3L, "carol", "secret", RoleName.USER, UserStatus.ONLINE);
        when(jwtService.parse("token-789")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("carol");
        when(loginUserDetailsService.loadUserByUsername("carol")).thenReturn(user);

        WebSocketJwtChannelInterceptor interceptor = new WebSocketJwtChannelInterceptor(jwtService, loginUserDetailsService);

        StompHeaderAccessor connectAccessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        connectAccessor.setSessionId("session-3");
        connectAccessor.setSessionAttributes(new HashMap<>());
        connectAccessor.setNativeHeader("Authorization", "Bearer token-789");
        Message<byte[]> connectMessage = MessageBuilder.createMessage(new byte[0], connectAccessor.getMessageHeaders());
        interceptor.preSend(connectMessage, mock(MessageChannel.class));

        StompHeaderAccessor subscribeAccessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        subscribeAccessor.setSessionId("session-3");
        subscribeAccessor.setDestination("/topic/user.carol.events");
        Message<byte[]> subscribeMessage = MessageBuilder.createMessage(new byte[0], subscribeAccessor.getMessageHeaders());

        Message<?> intercepted = interceptor.preSend(subscribeMessage, mock(MessageChannel.class));
        StompHeaderAccessor interceptedAccessor = StompHeaderAccessor.wrap(intercepted);

        assertNotNull(interceptedAccessor.getUser());
        assertEquals("carol", interceptedAccessor.getUser().getName());
    }

    @Test
    void subscribeRejectsAnotherUsersEventTopic() {
        Claims claims = mock(Claims.class);
        LoginUser user = new LoginUser(4L, "dave", "secret", RoleName.USER, UserStatus.ONLINE);
        when(jwtService.parse("token-999")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("dave");
        when(loginUserDetailsService.loadUserByUsername("dave")).thenReturn(user);

        WebSocketJwtChannelInterceptor interceptor = new WebSocketJwtChannelInterceptor(jwtService, loginUserDetailsService);

        StompHeaderAccessor connectAccessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        connectAccessor.setSessionId("session-4");
        connectAccessor.setSessionAttributes(new HashMap<>());
        connectAccessor.setNativeHeader("Authorization", "Bearer token-999");
        Message<byte[]> connectMessage = MessageBuilder.createMessage(new byte[0], connectAccessor.getMessageHeaders());
        interceptor.preSend(connectMessage, mock(MessageChannel.class));

        StompHeaderAccessor subscribeAccessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        subscribeAccessor.setSessionId("session-4");
        subscribeAccessor.setDestination("/topic/user.alice.events");
        Message<byte[]> subscribeMessage = MessageBuilder.createMessage(new byte[0], subscribeAccessor.getMessageHeaders());

        assertThrows(IllegalStateException.class, () -> interceptor.preSend(subscribeMessage, mock(MessageChannel.class)));
    }
}
