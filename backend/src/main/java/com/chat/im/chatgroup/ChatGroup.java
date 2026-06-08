package com.chat.im.chatgroup;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.common.enums.GroupStatus;
import com.chat.im.conversation.Conversation;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "chat_group")
public class ChatGroup extends BaseEntity {

    @Column(nullable = false, length = 80)
    private String groupName;

    @Column(length = 255)
    private String groupAvatar;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id")
    private User owner;

    @Column(length = 500)
    private String notice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GroupStatus status = GroupStatus.ACTIVE;

    private LocalDateTime disbandedAt;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;
}
