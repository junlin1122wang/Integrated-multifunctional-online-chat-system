package com.chat.im.wallet;

import com.chat.im.conversation.Conversation;
import com.chat.im.user.User;
import com.chat.im.common.entity.BaseEntity;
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
@Table(name = "wallet_red_packet_order")
public class RedPacketOrder extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_user_id")
    private User sender;

    @Column(nullable = false, length = 16)
    private String scope;

    @Column(nullable = false, length = 16)
    private String distributionType;

    @Column(nullable = false)
    private Long totalAmount;

    @Column(nullable = false)
    private Integer totalCount;

    @Column(nullable = false)
    private Integer claimedCount = 0;

    @Column(nullable = false)
    private Long remainingAmount;

    @Column(nullable = false)
    private Integer remainderSlots = 0;

    @Column(nullable = false, length = 24)
    private String status;

    private LocalDateTime expiresAt;

    private LocalDateTime finishedAt;

    private LocalDateTime refundAt;

    private Long messageId;
}
