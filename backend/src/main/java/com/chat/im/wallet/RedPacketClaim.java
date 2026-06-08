package com.chat.im.wallet;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
    name = "wallet_red_packet_claim",
    uniqueConstraints = @UniqueConstraint(name = "uk_red_packet_claim_order_user", columnNames = {"red_packet_order_id", "claimer_user_id"})
)
public class RedPacketClaim extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "red_packet_order_id")
    private RedPacketOrder redPacketOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claimer_user_id")
    private User claimer;

    @Column(nullable = false)
    private Long amount;

    @Column(nullable = false)
    private LocalDateTime claimedAt;
}
