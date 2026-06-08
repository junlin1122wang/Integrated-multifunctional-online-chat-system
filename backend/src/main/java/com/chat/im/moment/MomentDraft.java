package com.chat.im.moment;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.common.entity.LongListConverter;
import com.chat.im.common.entity.StringListConverter;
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
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "moment_drafts")
public class MomentDraft extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", unique = true)
    private User author;

    @Column(nullable = false, length = 2000)
    private String content = "";

    @Convert(converter = StringListConverter.class)
    @Column(length = 3000)
    private List<String> imageUrls;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MomentAudienceMode audienceMode = MomentAudienceMode.ALL_FRIENDS;

    @Convert(converter = LongListConverter.class)
    @Column(length = 2000)
    private List<Long> audienceUserIds;
}
