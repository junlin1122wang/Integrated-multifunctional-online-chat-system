package com.chat.im.message;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.common.enums.ContentType;
import com.chat.im.conversation.Conversation;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "private_message")
public class PrivateMessage extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_user_id")
    private User fromUser;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_user_id")
    private User toUser;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContentType contentType;

    @Column(nullable = false, length = 4000)
    private String content;

    @Column(length = 32)
    private String systemKind;

    @Column(length = 16)
    private String systemCallType;

    @Column(length = 32)
    private String systemCallResult;

    private Long systemDurationSeconds;

    @Column(length = 255)
    private String systemSummaryText;

    private Long systemOrderId;

    @Column(length = 32)
    private String systemOrderStatus;

    private Long systemAmount;

    private Long systemTotalAmount;

    private Integer systemTotalCount;

    private Integer systemClaimedCount;

    @Column(length = 32)
    private String systemDistributionType;

    private LocalDateTime systemExpiresAt;

    @Column(length = 255)
    private String systemClaimHint;

    private Long systemKingUserId;

    @Column(length = 80)
    private String systemKingNickname;

    private Long replyToMessageId;

    @Column(length = 80)
    private String replyToSenderNickname;

    @Column(length = 255)
    private String replyToPreview;

    @Column(nullable = false)
    private boolean recallFlag = false;

    @Column(nullable = false)
    private boolean deletedBySender = false;

    @Column(nullable = false)
    private boolean deletedByRecipient = false;

    @Column(nullable = false)
    private LocalDateTime sendTime;
}
