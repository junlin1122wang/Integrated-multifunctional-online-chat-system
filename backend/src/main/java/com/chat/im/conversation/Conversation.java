package com.chat.im.conversation;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.common.enums.ContentType;
import com.chat.im.common.enums.ConversationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "conversation")
public class Conversation extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConversationType type;

    @Column(nullable = false, unique = true, length = 120)
    private String conversationKey;

    @Column(length = 120)
    private String title;

    @Column(length = 255)
    private String avatarUrl;

    private Long lastMessageId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ContentType lastMessageType;

    @Column(length = 500)
    private String lastMessagePreview;

    private LocalDateTime lastMessageTime;
}
