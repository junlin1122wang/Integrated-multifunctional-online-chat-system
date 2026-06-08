package com.chat.im.user;

import com.chat.im.common.enums.UserStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    Optional<User> findByPhone(String phone);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByPhone(String phone);

    @Query("""
        select u from User u
        where u.id <> :excludedUserId
          and u.status <> :disabledStatus
          and (
            lower(u.username) like lower(concat('%', :keyword, '%'))
            or lower(u.nickname) like lower(concat('%', :keyword, '%'))
          )
        order by u.nickname asc, u.id desc
        """)
    List<User> searchUsers(
        @Param("excludedUserId") Long excludedUserId,
        @Param("disabledStatus") UserStatus disabledStatus,
        @Param("keyword") String keyword,
        Pageable pageable
    );
}
