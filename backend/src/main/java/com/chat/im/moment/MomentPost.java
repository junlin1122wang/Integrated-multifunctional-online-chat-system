package com.chat.im.moment;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.common.entity.LongListConverter;
import com.chat.im.common.enums.MomentAudienceMode;
import com.chat.im.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "moment_posts")
public class MomentPost extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id")
    private User author;

    @Column(nullable = false, length = 2000)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MomentAudienceMode audienceMode = MomentAudienceMode.ALL_FRIENDS;

    @Convert(converter = LongListConverter.class)
    @Column(length = 2000)
    private List<Long> audienceUserIds;

    @Column(nullable = false)
    private boolean pinned = false;

    private LocalDateTime pinnedAt;

    @Column(nullable = false)
    private boolean deleted = false;
}
