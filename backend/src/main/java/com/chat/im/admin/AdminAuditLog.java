package com.chat.im.admin;

import com.chat.im.common.entity.BaseEntity;
import com.chat.im.user.User;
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
@Table(name = "admin_audit_log")
public class AdminAuditLog extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admin_id")
    private User admin;

    @Column(nullable = false, length = 120)
    private String action;

    @Column(length = 120)
    private String targetType;

    @Column(length = 255)
    private String targetId;

    @Column(length = 1000)
    private String details;
}
