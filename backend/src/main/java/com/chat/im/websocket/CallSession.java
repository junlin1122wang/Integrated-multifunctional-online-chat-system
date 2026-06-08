package com.chat.im.websocket;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.conversation.Conversation;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "call_session")
public class CallSession extends BaseEntity {

    @Column(nullable = false, unique = true, length = 40)
    private String sessionId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "caller_user_id")
    private User caller;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "callee_user_id")
    private User callee;

    @Column(nullable = false, length = 16)
    private String callType;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(nullable = false)
    private LocalDateTime invitedAt;

    private LocalDateTime answeredAt;

    private LocalDateTime endedAt;

    private Long durationSeconds;

    private Long summaryMessageId;
}
