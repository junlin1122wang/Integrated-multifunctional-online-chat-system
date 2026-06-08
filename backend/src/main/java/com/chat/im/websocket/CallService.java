package com.chat.im.websocket;

import com.chat.im.common.enums.ConversationType;
import com.chat.im.common.enums.WsEventType;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.conversation.Conversation;
import com.chat.im.conversation.ConversationMember;
import com.chat.im.conversation.ConversationService;
import com.chat.im.message.MessageDtos;
import com.chat.im.message.MessageService;
import com.chat.im.user.User;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class CallService {

    private static final Duration NO_RESPONSE_TIMEOUT = Duration.ofSeconds(10);

    private final ConversationService conversationService;
    private final WsEventPublisher wsEventPublisher;
    private final PresenceBackend presenceBackend;
    private final CallSessionRepository callSessionRepository;
    private final MessageService messageService;
    private final PlatformTransactionManager transactionManager;
    private final SimpUserRegistry simpUserRegistry;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, ScheduledFuture<?>> timeoutTasks = new ConcurrentHashMap<>();

    @Transactional
    public void invite(User caller, CallWsDtos.InviteRequest request) {
        CallTarget target = resolvePrivateTarget(caller, request.conversationId());
        CallSession session = new CallSession();
        session.setSessionId(UUID.randomUUID().toString());
        session.setConversation(target.conversation());
        session.setCaller(caller);
        session.setCallee(target.recipient());
        session.setCallType(normalizeCallType(request.callType()));
        session.setStatus(CallSessionStatus.INVITED.name());
        session.setInvitedAt(now());
        CallSession saved = callSessionRepository.save(session);

        if (!hasActiveCallSession(target.recipient().getUsername())) {
            finalizeSession(saved, CallSessionStatus.OFFLINE, "offline");
            notifyInviteFailed(saved, "offline");
            return;
        }

        ConversationEventPayloads.CallInvitePayload payload = new ConversationEventPayloads.CallInvitePayload(
            saved.getSessionId(),
            target.conversation().getId(),
            caller.getId(),
            caller.getUsername(),
            caller.getNickname(),
            saved.getCallType()
        );
        publishCallEvent(saved, WsEventType.CALL_INVITE, payload);
        scheduleNoResponseTimeout(saved.getSessionId());
    }

    @Transactional
    public void respond(User responder, CallWsDtos.ResponseRequest request) {
        CallSession session = requirePendingSession(request.sessionId(), request.conversationId(), responder);
        if (!session.getCallee().getId().equals(responder.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Only the invited user can respond to the call");
        }
        cancelTimeout(session.getSessionId());
        String reason = normalizeReason(request.reason());
        if (Boolean.TRUE.equals(request.accepted())) {
            session.setStatus(CallSessionStatus.ACCEPTED.name());
            session.setAnsweredAt(now());
            publishResponse(session, responder, true, "accepted");
            return;
        }

        CallSessionStatus finalStatus = switch (reason) {
            case "busy" -> CallSessionStatus.BUSY;
            default -> CallSessionStatus.DECLINED;
        };
        finalizeSession(session, finalStatus, reason);
        publishResponse(session, responder, false, reason);
    }

    @Transactional
    public void signal(User sender, CallWsDtos.SignalRequest request) {
        CallSession session = requireOpenSession(request.sessionId(), request.conversationId(), sender);
        ConversationEventPayloads.CallSignalPayload payload = new ConversationEventPayloads.CallSignalPayload(
            session.getSessionId(),
            session.getConversation().getId(),
            sender.getId(),
            sender.getUsername(),
            sender.getNickname(),
            request.signalType(),
            request.sdp(),
            request.candidate(),
            request.sdpMid(),
            request.sdpMLineIndex()
        );
        publishCallEvent(session, WsEventType.CALL_SIGNAL, payload);
    }

    @Transactional
    public void end(User sender, CallWsDtos.EndRequest request) {
        CallSession session = requireOpenSession(request.sessionId(), request.conversationId(), sender);
        cancelTimeout(session.getSessionId());
        String normalizedReason = normalizeReason(request.reason());
        CallSessionStatus finalStatus = resolveFinalStatus(session, sender, normalizedReason);
        finalizeSession(session, finalStatus, normalizedReason);

        ConversationEventPayloads.CallEndedPayload payload = new ConversationEventPayloads.CallEndedPayload(
            session.getSessionId(),
            session.getConversation().getId(),
            sender.getId(),
            sender.getUsername(),
            sender.getNickname(),
            normalizedReason
        );
        publishCallEvent(session, WsEventType.CALL_ENDED, payload);
    }

    @PreDestroy
    void shutdownScheduler() {
        scheduler.shutdownNow();
    }

    private void scheduleNoResponseTimeout(String sessionId) {
        cancelTimeout(sessionId);
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        ScheduledFuture<?> task = scheduler.schedule(() ->
            transactionTemplate.executeWithoutResult(status -> timeoutNoResponse(sessionId)),
            NO_RESPONSE_TIMEOUT.toMillis(),
            TimeUnit.MILLISECONDS
        );
        timeoutTasks.put(sessionId, task);
    }

    private void timeoutNoResponse(String sessionId) {
        CallSession session = callSessionRepository.findBySessionId(sessionId).orElse(null);
        if (session == null || !CallSessionStatus.INVITED.name().equals(session.getStatus())) {
            return;
        }
        finalizeSession(session, CallSessionStatus.NO_RESPONSE, "no_response");
        publishResponse(session, session.getCallee(), false, "no_response");
        ConversationEventPayloads.CallEndedPayload payload = new ConversationEventPayloads.CallEndedPayload(
            session.getSessionId(),
            session.getConversation().getId(),
            session.getCaller().getId(),
            session.getCaller().getUsername(),
            session.getCaller().getNickname(),
            "no_response"
        );
        publishCallEvent(session, WsEventType.CALL_ENDED, payload);
    }

    private void publishResponse(CallSession session, User responder, boolean accepted, String reason) {
        ConversationEventPayloads.CallResponsePayload payload = new ConversationEventPayloads.CallResponsePayload(
            session.getSessionId(),
            session.getConversation().getId(),
            responder.getId(),
            responder.getUsername(),
            responder.getNickname(),
            accepted,
            reason
        );
        publishCallEvent(session, WsEventType.CALL_RESPONSE, payload);
    }

    private void notifyInviteFailed(CallSession session, String reason) {
        ConversationEventPayloads.CallResponsePayload payload = new ConversationEventPayloads.CallResponsePayload(
            session.getSessionId(),
            session.getConversation().getId(),
            session.getCallee().getId(),
            session.getCallee().getUsername(),
            session.getCallee().getNickname(),
            false,
            reason
        );
        publishCallEvent(session, WsEventType.CALL_RESPONSE, payload);
    }

    private void publishCallEvent(CallSession session, WsEventType type, Object payload) {
        Long conversationId = session.getConversation().getId();
        wsEventPublisher.publishUserEvent(session.getCaller().getUsername(), type, conversationId, payload);
        wsEventPublisher.publishUserEvent(session.getCallee().getUsername(), type, conversationId, payload);
    }

    private void finalizeSession(CallSession session, CallSessionStatus finalStatus, String reason) {
        if (isTerminal(session.getStatus())) {
            return;
        }
        session.setStatus(finalStatus.name());
        session.setEndedAt(now());
        if (session.getAnsweredAt() == null && finalStatus == CallSessionStatus.COMPLETED) {
            session.setAnsweredAt(session.getInvitedAt());
        }
        if (session.getAnsweredAt() != null && finalStatus == CallSessionStatus.COMPLETED) {
            long duration = ChronoUnit.SECONDS.between(session.getAnsweredAt(), session.getEndedAt());
            session.setDurationSeconds(Math.max(duration, 0));
        } else {
            session.setDurationSeconds(null);
        }

        MessageDtos.SystemMeta systemMeta = buildSystemMeta(session, finalStatus, reason);
        MessageDtos.MessageResponse summary = messageService.createPrivateSystemMessage(
            session.getConversation(),
            session.getCaller(),
            session.getCallee(),
            systemMeta
        );
        session.setSummaryMessageId(summary.id());
        cancelTimeout(session.getSessionId());
    }

    private MessageDtos.SystemMeta buildSystemMeta(CallSession session, CallSessionStatus finalStatus, String reason) {
        String summaryText = switch (finalStatus) {
            case COMPLETED -> formatCallLabel(session.getCallType()) + " 通话时长 " + formatDuration(session.getDurationSeconds());
            case OFFLINE -> formatCallLabel(session.getCallType()) + " 未接通：对方不在线";
            case NO_RESPONSE -> formatCallLabel(session.getCallType()) + " 未接通：对方无响应";
            case BUSY -> formatCallLabel(session.getCallType()) + " 未接通：对方忙线中";
            case DECLINED -> formatCallLabel(session.getCallType()) + " 已被拒绝";
            case CANCELLED -> formatCallLabel(session.getCallType()) + " 已取消";
            case CONNECTION_LOST -> formatCallLabel(session.getCallType()) + " 已断开";
            default -> formatCallLabel(session.getCallType()) + " 已结束";
        };
        return new MessageDtos.SystemMeta(
            "CALL_RECORD",
            session.getCallType(),
            finalStatus.name().toLowerCase(),
            session.getDurationSeconds(),
            summaryText
        );
    }

    private CallSessionStatus resolveFinalStatus(CallSession session, User sender, String reason) {
        if ("connection_lost".equals(reason)) {
            return CallSessionStatus.CONNECTION_LOST;
        }
        if (CallSessionStatus.ACCEPTED.name().equals(session.getStatus())) {
            return CallSessionStatus.COMPLETED;
        }
        if (sender.getId().equals(session.getCaller().getId())) {
            return CallSessionStatus.CANCELLED;
        }
        return CallSessionStatus.DECLINED;
    }

    private CallSession requirePendingSession(String sessionId, Long conversationId, User actor) {
        CallSession session = requireSession(sessionId, conversationId, actor);
        if (!CallSessionStatus.INVITED.name().equals(session.getStatus())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Call session is no longer pending");
        }
        return session;
    }

    private CallSession requireOpenSession(String sessionId, Long conversationId, User actor) {
        CallSession session = requireSession(sessionId, conversationId, actor);
        if (isTerminal(session.getStatus())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Call session has already ended");
        }
        return session;
    }

    private CallSession requireSession(String sessionId, Long conversationId, User actor) {
        CallSession session = callSessionRepository.findBySessionId(sessionId)
            .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Call session not found"));
        if (!session.getConversation().getId().equals(conversationId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Call session does not belong to the current conversation");
        }
        if (!session.getCaller().getId().equals(actor.getId()) && !session.getCallee().getId().equals(actor.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "You are not a participant in this call session");
        }
        return session;
    }

    private boolean isTerminal(String status) {
        return switch (CallSessionStatus.valueOf(status)) {
            case COMPLETED, OFFLINE, NO_RESPONSE, DECLINED, BUSY, CANCELLED, CONNECTION_LOST -> true;
            default -> false;
        };
    }

    private void cancelTimeout(String sessionId) {
        ScheduledFuture<?> task = timeoutTasks.remove(sessionId);
        if (task != null) {
            task.cancel(false);
        }
    }

    private boolean hasActiveCallSession(String username) {
        if (presenceBackend.hasActiveSession(username)) {
            return true;
        }
        if (username == null || username.isBlank()) {
            return false;
        }
        SimpUser user = simpUserRegistry.getUser(username);
        return user != null && user.hasSessions();
    }

    @Transactional(readOnly = true)
    private CallTarget resolvePrivateTarget(User actor, Long conversationId) {
        Conversation conversation = conversationService.requireConversation(conversationId);
        conversationService.requireMember(conversationId, actor);
        if (conversation.getType() != ConversationType.PRIVATE) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Real-time voice call only supports private conversations");
        }
        List<ConversationMember> members = conversationService.members(conversationId);
        User recipient = members.stream()
            .map(ConversationMember::getUser)
            .filter(candidate -> !candidate.getId().equals(actor.getId()))
            .findFirst()
            .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Call recipient not found"));
        return new CallTarget(conversation, recipient);
    }

    private LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private String normalizeReason(String reason) {
        return reason == null || reason.isBlank() ? "unknown" : reason.trim();
    }

    private String normalizeCallType(String callType) {
        if (callType == null || callType.isBlank()) {
            return "voice";
        }
        String normalized = callType.trim().toLowerCase();
        return "video".equals(normalized) ? "video" : "voice";
    }

    private String formatCallLabel(String callType) {
        return "video".equals(callType) ? "视频通话" : "语音通话";
    }

    private String formatDuration(Long durationSeconds) {
        long safeSeconds = durationSeconds == null ? 0 : Math.max(durationSeconds, 0);
        long minutes = safeSeconds / 60;
        long seconds = safeSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    private record CallTarget(Conversation conversation, User recipient) {
    }
}
