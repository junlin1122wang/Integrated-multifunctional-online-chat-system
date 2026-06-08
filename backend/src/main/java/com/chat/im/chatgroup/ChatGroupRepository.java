package com.chat.im.chatgroup;

import com.chat.im.common.enums.GroupStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

public interface ChatGroupRepository extends JpaRepository<ChatGroup, Long> {

    Optional<ChatGroup> findByConversationId(Long conversationId);

    @Query("""
        select g from ChatGroup g
        where g.status = :status
          and lower(g.groupName) like lower(concat('%', :keyword, '%'))
        order by g.updatedAt desc, g.id desc
        """)
    List<ChatGroup> searchByGroupName(
        @Param("status") GroupStatus status,
        @Param("keyword") String keyword,
        Pageable pageable
    );
}
