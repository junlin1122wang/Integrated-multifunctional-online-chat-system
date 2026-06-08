package com.chat.im.message;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupMessageRepository extends JpaRepository<GroupMessage, Long> {

    java.util.Optional<GroupMessage> findByIdAndConversationId(Long id, Long conversationId);

    List<GroupMessage> findByGroupIdAndEssenceFlagTrueOrderByEssenceSetAtDescIdDesc(Long groupId);

    List<GroupMessage> findByConversationIdOrderBySendTimeDesc(Long conversationId, Pageable pageable);

    List<GroupMessage> findByConversationIdOrderBySendTimeAsc(Long conversationId);

    void deleteByConversationId(Long conversationId);
}
