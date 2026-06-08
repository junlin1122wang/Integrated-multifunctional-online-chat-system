package com.chat.im.wallet;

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
@Table(name = "wallet_transfer_order")
public class TransferOrder extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_user_id")
    private User sender;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_user_id")
    private User recipient;

    @Column(nullable = false)
    private Long amount;

    @Column(nullable = false, length = 24)
    private String status;

    private LocalDateTime expiresAt;

    private LocalDateTime claimedAt;

    private LocalDateTime refundAt;

    private Long messageId;

    @Column(length = 255)
    private String remark;
}
