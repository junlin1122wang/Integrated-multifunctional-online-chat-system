package com.chat.im.chatgroup;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "group_chat_summary")
public class GroupChatSummary extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id")
    private ChatGroup group;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by_user_id")
    private User createdBy;

    @Column(nullable = false, length = 80)
    private String groupNameSnapshot;

    @Column(nullable = false, length = 40)
    private String scopeLabel;

    @Column(nullable = false)
    private Integer messageCount;

    @Column(nullable = false)
    private LocalDateTime rangeStart;

    @Column(nullable = false)
    private LocalDateTime rangeEnd;

    @Lob
    @Column(nullable = false, columnDefinition = "LONGTEXT")
    private String content;
}
