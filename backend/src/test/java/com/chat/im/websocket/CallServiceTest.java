package com.chat.im.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chat.im.common.enums.ContentType;
import com.chat.im.common.enums.WsEventType;
import com.chat.im.conversation.Conversation;
import com.chat.im.conversation.ConversationMember;
import com.chat.im.message.MessageDtos;
import com.chat.im.message.MessageService;
import com.chat.im.user.User;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class CallServiceTest {

    @Mock
    private com.chat.im.conversation.ConversationService conversationService;

    @Mock
    private WsEventPublisher wsEventPublisher;

    @Mock
    private PresenceBackend presenceBackend;

    @Mock
    private CallSessionRepository callSessionRepository;

    @Mock
    private MessageService messageService;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private SimpUserRegistry simpUserRegistry;

    private CallService callService;

    @BeforeEach
    void setUp() {
        callService = new CallService(
            conversationService,
            wsEventPublisher,
            presenceBackend,
            callSessionRepository,
            messageService,
            transactionManager,
            simpUserRegistry
        );
    }

    @AfterEach
    void tearDown() {
        callService.shutdownScheduler();
    }

    @Test
    void noResponseTimeoutIsTenSeconds() throws Exception {
        Field timeoutField = CallService.class.getDeclaredField("NO_RESPONSE_TIMEOUT");
        timeoutField.setAccessible(true);

        assertThat(timeoutField.get(null)).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void inviteCreatesOfflineCallRecordWhenRecipientIsUnavailable() {
        User caller = user(1L, "alice", "Alice");
        User callee = user(2L, "bob", "Bob");
        Conversation conversation = privateConversation(12L);
        stubPrivateConversation(caller, callee, conversation);
        when(presenceBackend.hasActiveSession("bob")).thenReturn(false);
        when(callSessionRepository.save(any(CallSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(messageService.createPrivateSystemMessage(eq(conversation), eq(caller), eq(callee), any()))
            .thenReturn(messageResponse(101L, conversation.getId(), caller));

        callService.invite(caller, new CallWsDtos.InviteRequest(conversation.getId(), "voice"));

        ArgumentCaptor<MessageDtos.SystemMeta> systemMetaCaptor = ArgumentCaptor.forClass(MessageDtos.SystemMeta.class);
        verify(messageService).createPrivateSystemMessage(eq(conversation), eq(caller), eq(callee), systemMetaCaptor.capture());
        MessageDtos.SystemMeta systemMeta = systemMetaCaptor.getValue();
        assertThat(systemMeta.kind()).isEqualTo("CALL_RECORD");
        assertThat(systemMeta.result()).isEqualTo("offline");
        assertThat(systemMeta.durationSeconds()).isNull();
        assertThat(systemMeta.summaryText()).contains("未接通：对方不在线");

        ArgumentCaptor<ConversationEventPayloads.CallResponsePayload> responseCaptor =
            ArgumentCaptor.forClass(ConversationEventPayloads.CallResponsePayload.class);
        verify(wsEventPublisher).publishUserEvent(eq("alice"), eq(WsEventType.CALL_RESPONSE), eq(12L), responseCaptor.capture());
        verify(wsEventPublisher).publishUserEvent(eq("bob"), eq(WsEventType.CALL_RESPONSE), eq(12L), any());
        assertThat(responseCaptor.getValue().reason()).isEqualTo("offline");
        verify(wsEventPublisher, never()).publishConversationEvent(eq(WsEventType.CALL_INVITE), eq(12L), any());
    }

    @Test
    void inviteStillRingsWhenWebSocketSessionIsActiveAfterPresenceCacheExpires() {
        User caller = user(1L, "alice", "Alice");
        User callee = user(2L, "bob", "Bob");
        Conversation conversation = privateConversation(12L);
        stubPrivateConversation(caller, callee, conversation);
        when(presenceBackend.hasActiveSession("bob")).thenReturn(false);
        when(callSessionRepository.save(any(CallSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        SimpUser simpUser = mock(SimpUser.class);
        when(simpUser.hasSessions()).thenReturn(true);
        when(simpUserRegistry.getUser("bob")).thenReturn(simpUser);

        callService.invite(caller, new CallWsDtos.InviteRequest(conversation.getId(), "video"));

        verify(wsEventPublisher).publishUserEvent(eq("alice"), eq(WsEventType.CALL_INVITE), eq(12L), any());
        verify(wsEventPublisher).publishUserEvent(eq("bob"), eq(WsEventType.CALL_INVITE), eq(12L), any());
        verify(wsEventPublisher, never()).publishConversationEvent(eq(WsEventType.CALL_RESPONSE), eq(12L), any());
        verify(messageService, never()).createPrivateSystemMessage(eq(conversation), eq(caller), eq(callee), any());
    }

    @Test
    void timeoutCreatesNoResponseCallRecord() throws Exception {
        User caller = user(1L, "alice", "Alice");
        User callee = user(2L, "bob", "Bob");
        Conversation conversation = privateConversation(12L);
        CallSession session = session("session-no-response", conversation, caller, callee, "video", CallSessionStatus.INVITED);
        session.setInvitedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
        when(callSessionRepository.findBySessionId(session.getSessionId())).thenReturn(Optional.of(session));
        when(messageService.createPrivateSystemMessage(eq(conversation), eq(caller), eq(callee), any()))
            .thenReturn(messageResponse(102L, conversation.getId(), caller));

        Method timeoutMethod = CallService.class.getDeclaredMethod("timeoutNoResponse", String.class);
        timeoutMethod.setAccessible(true);
        timeoutMethod.invoke(callService, session.getSessionId());

        ArgumentCaptor<MessageDtos.SystemMeta> systemMetaCaptor = ArgumentCaptor.forClass(MessageDtos.SystemMeta.class);
        verify(messageService).createPrivateSystemMessage(eq(conversation), eq(caller), eq(callee), systemMetaCaptor.capture());
        MessageDtos.SystemMeta systemMeta = systemMetaCaptor.getValue();
        assertThat(systemMeta.kind()).isEqualTo("CALL_RECORD");
        assertThat(systemMeta.result()).isEqualTo("no_response");
        assertThat(systemMeta.summaryText()).contains("未接通：对方无响应");
        assertThat(session.getStatus()).isEqualTo(CallSessionStatus.NO_RESPONSE.name());
        assertThat(session.getSummaryMessageId()).isEqualTo(102L);

        ArgumentCaptor<ConversationEventPayloads.CallResponsePayload> responseCaptor =
            ArgumentCaptor.forClass(ConversationEventPayloads.CallResponsePayload.class);
        verify(wsEventPublisher).publishUserEvent(eq("alice"), eq(WsEventType.CALL_RESPONSE), eq(12L), responseCaptor.capture());
        verify(wsEventPublisher).publishUserEvent(eq("bob"), eq(WsEventType.CALL_RESPONSE), eq(12L), any());
        assertThat(responseCaptor.getValue().accepted()).isFalse();
        assertThat(responseCaptor.getValue().reason()).isEqualTo("no_response");

        ArgumentCaptor<ConversationEventPayloads.CallEndedPayload> endedCaptor =
            ArgumentCaptor.forClass(ConversationEventPayloads.CallEndedPayload.class);
        verify(wsEventPublisher).publishUserEvent(eq("alice"), eq(WsEventType.CALL_ENDED), eq(12L), endedCaptor.capture());
        verify(wsEventPublisher).publishUserEvent(eq("bob"), eq(WsEventType.CALL_ENDED), eq(12L), any());
        assertThat(endedCaptor.getValue().reason()).isEqualTo("no_response");
    }

    @Test
    void endingAcceptedCallCreatesDurationCallRecord() {
        User caller = user(1L, "alice", "Alice");
        User callee = user(2L, "bob", "Bob");
        Conversation conversation = privateConversation(12L);
        CallSession session = session("session-completed", conversation, caller, callee, "voice", CallSessionStatus.ACCEPTED);
        session.setInvitedAt(LocalDateTime.now().minusSeconds(66).truncatedTo(ChronoUnit.MICROS));
        session.setAnsweredAt(LocalDateTime.now().minusSeconds(65).truncatedTo(ChronoUnit.MICROS));
        when(callSessionRepository.findBySessionId(session.getSessionId())).thenReturn(Optional.of(session));
        when(messageService.createPrivateSystemMessage(eq(conversation), eq(caller), eq(callee), any()))
            .thenReturn(messageResponse(103L, conversation.getId(), caller));

        callService.end(caller, new CallWsDtos.EndRequest(session.getSessionId(), conversation.getId(), "hangup"));

        ArgumentCaptor<MessageDtos.SystemMeta> systemMetaCaptor = ArgumentCaptor.forClass(MessageDtos.SystemMeta.class);
        verify(messageService).createPrivateSystemMessage(eq(conversation), eq(caller), eq(callee), systemMetaCaptor.capture());
        MessageDtos.SystemMeta systemMeta = systemMetaCaptor.getValue();
        assertThat(systemMeta.kind()).isEqualTo("CALL_RECORD");
        assertThat(systemMeta.result()).isEqualTo("completed");
        assertThat(systemMeta.durationSeconds()).isNotNull();
        assertThat(systemMeta.durationSeconds()).isGreaterThanOrEqualTo(64L);
        assertThat(systemMeta.summaryText()).contains("通话时长");
        assertThat(session.getStatus()).isEqualTo(CallSessionStatus.COMPLETED.name());
        assertThat(session.getSummaryMessageId()).isEqualTo(103L);

        ArgumentCaptor<ConversationEventPayloads.CallEndedPayload> endedCaptor =
            ArgumentCaptor.forClass(ConversationEventPayloads.CallEndedPayload.class);
        verify(wsEventPublisher).publishUserEvent(eq("alice"), eq(WsEventType.CALL_ENDED), eq(12L), endedCaptor.capture());
        verify(wsEventPublisher).publishUserEvent(eq("bob"), eq(WsEventType.CALL_ENDED), eq(12L), any());
        assertThat(endedCaptor.getValue().reason()).isEqualTo("hangup");
    }

    private void stubPrivateConversation(User actor, User peer, Conversation conversation) {
        when(conversationService.requireConversation(conversation.getId())).thenReturn(conversation);
        when(conversationService.requireMember(conversation.getId(), actor)).thenReturn(member(conversation, actor));
        when(conversationService.members(conversation.getId())).thenReturn(List.of(
            member(conversation, actor),
            member(conversation, peer)
        ));
    }

    private CallSession session(
        String sessionId,
        Conversation conversation,
        User caller,
        User callee,
        String callType,
        CallSessionStatus status
    ) {
        CallSession session = new CallSession();
        session.setSessionId(sessionId);
        session.setConversation(conversation);
        session.setCaller(caller);
        session.setCallee(callee);
        session.setCallType(callType);
        session.setStatus(status.name());
        return session;
    }

    private Conversation privateConversation(Long id) {
        Conversation conversation = new Conversation();
        conversation.setId(id);
        conversation.setType(com.chat.im.common.enums.ConversationType.PRIVATE);
        conversation.setConversationKey("private:1:2");
        return conversation;
    }

    private ConversationMember member(Conversation conversation, User user) {
        ConversationMember member = new ConversationMember();
        member.setConversation(conversation);
        member.setUser(user);
        return member;
    }

    private MessageDtos.MessageResponse messageResponse(Long id, Long conversationId, User sender) {
        return new MessageDtos.MessageResponse(
            id,
            conversationId,
            ContentType.SYSTEM,
            "system",
            false,
            new MessageDtos.SenderView(sender.getId(), sender.getUsername(), sender.getNickname(), sender.getAvatarUrl()),
            LocalDateTime.now(),
            List.of(),
            null,
            null,
            null,
            null,
            null,
            null
        );
    }

    private User user(Long id, String username, String nickname) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(nickname);
        return user;
    }
}
