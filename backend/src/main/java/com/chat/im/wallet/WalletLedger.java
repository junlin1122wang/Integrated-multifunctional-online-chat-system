package com.chat.im.wallet;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "wallet_ledger")
public class WalletLedger extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 40)
    private String type;

    @Column(nullable = false)
    private Long amount;

    @Column(nullable = false, length = 8)
    private String direction;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(length = 32)
    private String relatedOrderType;

    private Long relatedOrderId;

    @Column(nullable = false)
    private Long balanceAfter;

    @Column(length = 255)
    private String remark;
}
