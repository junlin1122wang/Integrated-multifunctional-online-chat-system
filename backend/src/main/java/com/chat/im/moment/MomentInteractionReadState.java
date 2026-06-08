package com.chat.im.moment;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.user.User;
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
    name = "moment_interaction_read_state",
    uniqueConstraints = @UniqueConstraint(name = "uk_moment_interaction_read_user", columnNames = "user_id")
)
public class MomentInteractionReadState extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    private LocalDateTime lastReadAt;
}
