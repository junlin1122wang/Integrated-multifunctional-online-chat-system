package com.chat.im.websocket;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public final class CallWsDtos {

    private CallWsDtos() {
    }

    public record InviteRequest(
        @NotNull(message = "Conversation is required")
        Long conversationId,
        String callType
    ) {
    }

    public record ResponseRequest(
        @NotBlank(message = "Session id is required")
        String sessionId,
        @NotNull(message = "Conversation is required")
        Long conversationId,
        @NotNull(message = "Accepted flag is required")
        Boolean accepted,
        String reason
    ) {
    }

    public record SignalRequest(
        @NotBlank(message = "Session id is required")
        String sessionId,
        @NotNull(message = "Conversation is required")
        Long conversationId,
        @NotBlank(message = "Signal type is required")
        String signalType,
        String sdp,
        String candidate,
        String sdpMid,
        Integer sdpMLineIndex
    ) {
    }

    public record EndRequest(
        @NotBlank(message = "Session id is required")
        String sessionId,
        @NotNull(message = "Conversation is required")
        Long conversationId,
        String reason
    ) {
    }
}
