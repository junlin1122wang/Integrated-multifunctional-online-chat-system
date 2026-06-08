package com.chat.im.message;

import com.chat.im.chatgroup.ChatGroup;
import com.chat.im.common.entity.BaseEntity;
import com.chat.im.common.entity.StringListConverter;
import com.chat.im.common.enums.ContentType;
import com.chat.im.conversation.Conversation;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "group_message")
public class GroupMessage extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id")
    private ChatGroup group;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_user_id")
    private User fromUser;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContentType contentType;

    @Column(nullable = false, length = 4000)
    private String content;

    @Convert(converter = StringListConverter.class)
    @Column(length = 500)
    private List<String> atUserIds;

    @Column(length = 80)
    private String senderGroupNickname;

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
    private boolean essenceFlag = false;

    private LocalDateTime essenceSetAt;

    private Long essenceSetByUserId;

    @Column(length = 1000)
    private String deletedByUserIds;

    @Column(nullable = false)
    private LocalDateTime sendTime;
}
