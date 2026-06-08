package com.chat.im.user;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.common.enums.MomentVisibilityWindow;
import com.chat.im.common.enums.RoleName;
import com.chat.im.common.enums.UserStatus;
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
@Table(name = "users")
public class User extends BaseEntity {

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(unique = true, length = 120)
    private String email;

    @Column(unique = true, length = 30)
    private String phone;

    @Column(nullable = false)
    private String password;

    @Column(nullable = false, length = 80)
    private String nickname;

    @Column(length = 255)
    private String avatarUrl;

    @Column(length = 255)
    private String signature;

    @Column(length = 255)
    private String qzoneUrl;

    private LocalDateTime lastLoginTime;

    @Column(nullable = false)
    private Integer loginCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.OFFLINE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RoleName role = RoleName.USER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MomentVisibilityWindow momentVisibilityWindow = MomentVisibilityWindow.ALL;
}
