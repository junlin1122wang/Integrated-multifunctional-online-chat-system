package com.chat.im.chatgroup;

import com.chat.im.common.entity.BaseEntity;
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
@Table(name = "group_poll_option")
public class GroupPollOption extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "poll_id")
    private GroupPoll poll;

    @Column(nullable = false, length = 120)
    private String optionText;

    @Column(nullable = false)
    private Integer sortOrder = 0;
}
