package com.chat.im.chatgroup;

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
@Table(name = "group_poll")
public class GroupPoll extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id")
    private ChatGroup group;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "creator_id")
    private User creator;

    @Column(nullable = false, length = 120)
    private String question;

    @Column(nullable = false)
    private boolean multipleChoice = false;

    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private boolean closed = false;
}
