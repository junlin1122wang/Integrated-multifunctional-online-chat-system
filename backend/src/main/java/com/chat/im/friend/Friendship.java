package com.chat.im.friend;

import com.chat.im.common.entity.BaseEntity;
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
@Table(name = "friendship")
public class Friendship extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id")
    private User owner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "friend_id")
    private User friend;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "friend_group_id")
    private FriendGroup friendGroup;

    @Column(length = 120)
    private String remark;

    @Column(nullable = false)
    private boolean blocked = false;

    @Column(nullable = false)
    private boolean specialCare = false;

    private LocalDateTime specialCareSetAt;
}
